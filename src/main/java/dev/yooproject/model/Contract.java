package dev.yooproject.model;

import java.time.DayOfWeek;
import java.time.Duration;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

public record Contract(Duration weeklyTarget, Set<DayOfWeek> workDays, int vacationDays, FederalState state) {

    public Contract {
        Objects.requireNonNull(weeklyTarget, "weeklyTarget");
        Objects.requireNonNull(state, "state");
        if (weeklyTarget.isNegative() || weeklyTarget.isZero() || weeklyTarget.compareTo(Duration.ofHours(80)) > 0) {
            throw new IllegalArgumentException("error.contract.weekly");
        }
        if (vacationDays < 0 || vacationDays > 365) {
            throw new IllegalArgumentException("error.contract.vacation");
        }
        if (workDays == null || workDays.isEmpty()) {
            throw new IllegalArgumentException("error.contract.workdays");
        }
        workDays = Collections.unmodifiableSet(EnumSet.copyOf(workDays));
    }

    public static Contract standard() {
        return new Contract(Duration.ofHours(40), EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), 30, FederalState.NW);
    }

    public Duration dailyTarget() {
        return weeklyTarget.dividedBy(workDays.size());
    }
}
