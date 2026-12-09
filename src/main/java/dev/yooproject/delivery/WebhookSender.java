package dev.yooproject.delivery;

import dev.yooproject.export.ReportService.Report;
import dev.yooproject.model.DeliverySettings;
import dev.yooproject.security.Crypto;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

final class WebhookSender implements ReportSender {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");

    private final DeliverySettings settings;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    WebhookSender(DeliverySettings settings) {
        this.settings = settings;
    }

    @Override
    public void send(Report report) throws IOException {
        var uri = target();
        var request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", "Stundenzettel/2.0")
                .header("X-Stundenzettel-Signature", "sha256=" + Crypto.hmac(settings.signingSecret(), report.json()))
                .POST(HttpRequest.BodyPublishers.ofString(report.json(), StandardCharsets.UTF_8));
        if (!settings.apiKey().isEmpty()) {
            request.header("Authorization", "Bearer " + settings.apiKey());
        }
        try {
            var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                var body = response.body() == null ? "" : response.body();
                throw new DeliveryException("HTTP " + response.statusCode() + (body.isBlank() ? "" : ": "
                        + body.substring(0, Math.min(200, body.length()))));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DeliveryException("error.delivery.interrupted", e);
        }
    }

    private URI target() throws DeliveryException {
        URI uri;
        try {
            uri = URI.create(settings.webhookUrl());
        } catch (IllegalArgumentException e) {
            throw new DeliveryException("error.delivery.url", e);
        }
        var scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        var host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (host.isEmpty() || !(scheme.equals("https") || (scheme.equals("http") && LOCAL_HOSTS.contains(host)))) {
            throw new DeliveryException("error.delivery.url");
        }
        return uri;
    }
}
