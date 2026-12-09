package dev.yooproject.model;

import java.time.Duration;
import java.util.Objects;

public record OrgSettings(String company, int idleMinutes, boolean autoBreak, boolean autoStop, Duration dailyLimit,
                          DeliverySettings delivery) {

    public OrgSettings {
        company = company == null ? "" : company.strip();
        Objects.requireNonNull(delivery, "delivery");
        dailyLimit = dailyLimit == null ? Duration.ofHours(10) : dailyLimit;
        if (idleMinutes < 0 || idleMinutes > 240) {
            throw new IllegalArgumentException("error.org.idle");
        }
        if (dailyLimit.compareTo(Duration.ofHours(1)) < 0 || dailyLimit.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("error.org.limit");
        }
    }

    public static OrgSettings defaults(String signingSecret) {
        return new OrgSettings("", 10, true, false, Duration.ofHours(10), DeliverySettings.disabled(signingSecret));
    }

    public OrgSettings withDelivery(DeliverySettings value) {
        return new OrgSettings(company, idleMinutes, autoBreak, autoStop, dailyLimit, value);
    }
}
