package dev.yooproject.service;

import dev.yooproject.model.WorkDay;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public final class WorkTimeRules {

    public enum Kind { OVERLAP, SHORT_BREAK, OVER_LIMIT }

    public record Issue(Kind kind, long value, long threshold) {
    }

    private static final Duration SIX_HOURS = Duration.ofHours(6);
    private static final Duration NINE_HOURS = Duration.ofHours(9);
    private static final int MIN_BREAK_BLOCK = 15;

    private WorkTimeRules() {
    }

    public static long requiredBreakMinutes(Duration worked) {
        return worked.compareTo(NINE_HOURS) > 0 ? 45 : worked.compareTo(SIX_HOURS) > 0 ? 30 : 0;
    }

    public static long breakMinutes(WorkDay day) {
        long minutes = 0;
        int previousEnd = -1;
        for (var entry : day.entries()) {
            minutes += entry.pause().toMinutes();
            if (previousEnd >= 0) {
                int gap = entry.startMinute() - previousEnd;
                if (gap >= MIN_BREAK_BLOCK) {
                    minutes += gap;
                }
            }
            previousEnd = Math.max(previousEnd, entry.endMinute());
        }
        return minutes;
    }

    public static boolean hasOverlap(WorkDay day) {
        int previousEnd = -1;
        for (var entry : day.entries()) {
            if (previousEnd >= 0 && entry.startMinute() < previousEnd) {
                return true;
            }
            previousEnd = Math.max(previousEnd, entry.endMinute());
        }
        return false;
    }

    public static List<Issue> check(WorkDay day, Duration limit) {
        if (day.entries().isEmpty()) {
            return List.of();
        }
        var issues = new ArrayList<Issue>(3);
        var worked = day.worked();
        if (hasOverlap(day)) {
            issues.add(new Issue(Kind.OVERLAP, 0, 0));
        }
        long required = requiredBreakMinutes(worked);
        if (breakMinutes(day) < required) {
            issues.add(new Issue(Kind.SHORT_BREAK, required, required == 45 ? 9 : 6));
        }
        if (worked.compareTo(limit) > 0) {
            issues.add(new Issue(Kind.OVER_LIMIT, limit.toHours(), 0));
        }
        return issues;
    }
}
