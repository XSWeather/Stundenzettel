package dev.yooproject.delivery;

import dev.yooproject.export.ReportService.Report;
import dev.yooproject.model.DeliverySettings;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

final class SmtpSender implements ReportSender {

    private static final int TIMEOUT_MS = 20_000;
    private static final String CRLF = "\r\n";

    private final DeliverySettings settings;

    SmtpSender(DeliverySettings settings) {
        this.settings = settings;
    }

    @Override
    public void send(Report report) throws IOException {
        var recipients = settings.recipientList();
        if (settings.smtpHost().isEmpty() || settings.sender().isEmpty() || recipients.isEmpty()) {
            throw new DeliveryException("error.delivery.incomplete");
        }
        try (var session = new Session(connect())) {
            session.expect(220);
            var capabilities = session.command("EHLO " + localName(), 250);
            if (settings.security() == DeliverySettings.Security.STARTTLS) {
                if (!capabilities.toUpperCase(Locale.ROOT).contains("STARTTLS")) {
                    throw new DeliveryException("error.delivery.starttls");
                }
                session.command("STARTTLS", 220);
                session.upgrade(secure(session.socket));
                capabilities = session.command("EHLO " + localName(), 250);
            }
            if (!settings.smtpUser().isEmpty()) {
                authenticate(session, capabilities.toUpperCase(Locale.ROOT));
            }
            session.command("MAIL FROM:<" + address(settings.sender()) + ">", 250);
            for (var recipient : recipients) {
                session.command("RCPT TO:<" + address(recipient) + ">", 250, 251);
            }
            session.command("DATA", 354);
            session.write(message(report, recipients));
            session.command(".", 250);
            session.commandQuietly("QUIT");
        }
    }

    private Socket connect() throws IOException {
        var socket = new Socket();
        socket.connect(new InetSocketAddress(settings.smtpHost(), settings.smtpPort()), TIMEOUT_MS);
        socket.setSoTimeout(TIMEOUT_MS);
        return settings.security() == DeliverySettings.Security.SSL ? secure(socket) : socket;
    }

    private SSLSocket secure(Socket plain) throws IOException {
        var ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                .createSocket(plain, settings.smtpHost(), settings.smtpPort(), true);
        var parameters = ssl.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        ssl.setSSLParameters(parameters);
        ssl.setSoTimeout(TIMEOUT_MS);
        ssl.startHandshake();
        return ssl;
    }

    private void authenticate(Session session, String capabilities) throws IOException {
        var encoder = Base64.getEncoder();
        if (capabilities.contains("PLAIN") || !capabilities.contains("LOGIN")) {
            var token = "\0" + settings.smtpUser() + "\0" + settings.smtpPassword();
            session.command("AUTH PLAIN " + encoder.encodeToString(token.getBytes(StandardCharsets.UTF_8)), 235);
            return;
        }
        session.command("AUTH LOGIN", 334);
        session.command(encoder.encodeToString(settings.smtpUser().getBytes(StandardCharsets.UTF_8)), 334);
        session.command(encoder.encodeToString(settings.smtpPassword().getBytes(StandardCharsets.UTF_8)), 235);
    }

    private String message(Report report, java.util.List<String> recipients) {
        var boundary = "=_sz_" + UUID.randomUUID().toString().replace("-", "");
        var domain = address(settings.sender()).substring(address(settings.sender()).indexOf('@') + 1);
        var out = new StringBuilder(report.json().length() * 2);
        header(out, "From", address(settings.sender()));
        header(out, "To", String.join(", ", recipients.stream().map(SmtpSender::address).toList()));
        header(out, "Subject", encodeWord(report.subject()));
        header(out, "Date", DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now()));
        header(out, "Message-ID", "<" + UUID.randomUUID() + "@" + domain + ">");
        header(out, "MIME-Version", "1.0");
        header(out, "X-Mailer", "Stundenzettel");
        header(out, "Content-Type", "multipart/mixed; boundary=\"" + boundary + "\"");
        out.append(CRLF);
        part(out, boundary, "text/plain; charset=UTF-8", null, report.body());
        part(out, boundary, "text/csv; charset=UTF-8", report.fileName() + ".csv", '﻿' + report.csv());
        part(out, boundary, "application/json; charset=UTF-8", report.fileName() + ".json", report.json());
        out.append("--").append(boundary).append("--").append(CRLF);
        return out.toString();
    }

    private static void part(StringBuilder out, String boundary, String type, String fileName, String content) {
        out.append("--").append(boundary).append(CRLF);
        header(out, "Content-Type", type + (fileName == null ? "" : "; name=\"" + fileName + "\""));
        header(out, "Content-Transfer-Encoding", "base64");
        if (fileName != null) {
            header(out, "Content-Disposition", "attachment; filename=\"" + fileName + "\"");
        }
        out.append(CRLF);
        var encoded = Base64.getMimeEncoder(76, CRLF.getBytes(StandardCharsets.US_ASCII))
                .encodeToString(content.getBytes(StandardCharsets.UTF_8));
        out.append(encoded).append(CRLF);
    }

    private static void header(StringBuilder out, String name, String value) {
        out.append(name).append(": ").append(value.replaceAll("[\\r\\n]+", " ")).append(CRLF);
    }

    private static String encodeWord(String text) {
        boolean ascii = text.chars().allMatch(c -> c >= 0x20 && c < 0x7F);
        return ascii ? text : "=?UTF-8?B?" + Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)) + "?=";
    }

    private static String address(String value) {
        var trimmed = value.strip();
        int open = trimmed.indexOf('<');
        int close = trimmed.indexOf('>');
        var address = open >= 0 && close > open ? trimmed.substring(open + 1, close) : trimmed;
        if (address.isEmpty() || address.chars().anyMatch(c -> c <= ' ' || c == '<' || c == '>') || !address.contains("@")) {
            throw new IllegalArgumentException("error.email.invalid");
        }
        return address;
    }

    private static String localName() {
        try {
            var name = java.net.InetAddress.getLocalHost().getCanonicalHostName();
            return name.contains(".") ? name : "[127.0.0.1]";
        } catch (IOException e) {
            return "[127.0.0.1]";
        }
    }

    private static final class Session implements AutoCloseable {
        private Socket socket;
        private BufferedReader reader;
        private OutputStream output;

        Session(Socket socket) throws IOException {
            upgrade(socket);
        }

        void upgrade(Socket next) throws IOException {
            socket = next;
            reader = new BufferedReader(new InputStreamReader(next.getInputStream(), StandardCharsets.UTF_8));
            output = next.getOutputStream();
        }

        String command(String line, int... expected) throws IOException {
            output.write((line + CRLF).getBytes(StandardCharsets.UTF_8));
            output.flush();
            return expect(expected);
        }

        void commandQuietly(String line) {
            try {
                command(line, 221);
            } catch (IOException ignored) {
            }
        }

        void write(String data) throws IOException {
            var out = new StringBuilder(data.length() + 64);
            for (var line : data.split(CRLF, -1)) {
                if (line.startsWith(".")) {
                    out.append('.');
                }
                out.append(line).append(CRLF);
            }
            output.write(out.toString().getBytes(StandardCharsets.UTF_8));
        }

        String expect(int... expected) throws IOException {
            var reply = new StringBuilder();
            String line;
            do {
                line = reader.readLine();
                if (line == null) {
                    throw new DeliveryException("error.delivery.closed");
                }
                reply.append(line).append('\n');
            } while (line.length() > 3 && line.charAt(3) == '-');
            int code;
            try {
                code = Integer.parseInt(line.substring(0, 3));
            } catch (RuntimeException e) {
                throw new DeliveryException("SMTP: " + line.strip());
            }
            for (int e : expected) {
                if (e == code) {
                    return reply.toString();
                }
            }
            throw new DeliveryException("SMTP " + reply.toString().strip());
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
