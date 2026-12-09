package dev.yooproject.model;

import java.util.Arrays;
import java.util.List;

public record DeliverySettings(Mode mode, String smtpHost, int smtpPort, Security security, String smtpUser,
                               String smtpPassword, String sender, String recipients, String webhookUrl,
                               String apiKey, String signingSecret) {

    public enum Mode { NONE, EMAIL, WEBHOOK }

    public enum Security { SSL, STARTTLS, NONE }

    public DeliverySettings {
        mode = mode == null ? Mode.NONE : mode;
        security = security == null ? Security.STARTTLS : security;
        smtpHost = clean(smtpHost);
        smtpUser = clean(smtpUser);
        smtpPassword = smtpPassword == null ? "" : smtpPassword;
        sender = clean(sender);
        recipients = clean(recipients);
        webhookUrl = clean(webhookUrl);
        apiKey = clean(apiKey);
        signingSecret = clean(signingSecret);
        if (smtpPort < 0 || smtpPort > 65535) {
            throw new IllegalArgumentException("error.delivery.port");
        }
    }

    public static DeliverySettings disabled(String signingSecret) {
        return new DeliverySettings(Mode.NONE, "", 587, Security.STARTTLS, "", "", "", "", "", "", signingSecret);
    }

    public List<String> recipientList() {
        return Arrays.stream(recipients.split("[,;\\s]+")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }
}
