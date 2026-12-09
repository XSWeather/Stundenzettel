package dev.yooproject.model;

import java.time.Duration;
import java.util.Objects;

public record OrgSettings(String company, int idleMinutes, boolean autoBreak, boolean autoStop, Duration dailyLimit,
                          DeliverySettings delivery, SecuritySettings security) {

    public OrgSettings {
        company = Text.plain(company, 120);
        Objects.requireNonNull(delivery, "delivery");
        security = security == null ? SecuritySettings.defaults() : security;
        dailyLimit = dailyLimit == null ? Duration.ofHours(10) : dailyLimit;
        if (idleMinutes < 0 || idleMinutes > 240) {
            throw new IllegalArgumentException("error.org.idle");
        }
        if (dailyLimit.compareTo(Duration.ofHours(1)) < 0 || dailyLimit.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("error.org.limit");
        }
    }

    public OrgSettings(String company, int idleMinutes, boolean autoBreak, boolean autoStop, Duration dailyLimit,
                       DeliverySettings delivery) {
        this(company, idleMinutes, autoBreak, autoStop, dailyLimit, delivery, SecuritySettings.defaults());
    }

    public static OrgSettings defaults(String signingSecret) {
        return new OrgSettings("", 10, true, false, Duration.ofHours(10), DeliverySettings.disabled(signingSecret),
                SecuritySettings.defaults());
    }

    public OrgSettings withDelivery(DeliverySettings value) {
        return new OrgSettings(company, idleMinutes, autoBreak, autoStop, dailyLimit, value, security);
    }

    public OrgSettings withSecurity(SecuritySettings value) {
        return new OrgSettings(company, idleMinutes, autoBreak, autoStop, dailyLimit, delivery, value);
    }
}
