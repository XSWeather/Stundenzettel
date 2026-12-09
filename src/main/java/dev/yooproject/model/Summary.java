package dev.yooproject.model;

import java.time.Duration;

public record Summary(Duration target, Duration worked, int vacationDays, int sickDays) {

    public static final Summary EMPTY = new Summary(Duration.ZERO, Duration.ZERO, 0, 0);

    public Duration balance() {
        return worked.minus(target);
    }
}
