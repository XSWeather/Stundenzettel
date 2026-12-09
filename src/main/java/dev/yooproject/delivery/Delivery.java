package dev.yooproject.delivery;

import dev.yooproject.model.DeliverySettings;

import java.util.Optional;

public final class Delivery {

    private Delivery() {
    }

    public static Optional<ReportSender> sender(DeliverySettings settings) {
        return switch (settings.mode()) {
            case EMAIL -> Optional.of(new SmtpSender(settings));
            case WEBHOOK -> Optional.of(new WebhookSender(settings));
            case NONE -> Optional.empty();
        };
    }
}
