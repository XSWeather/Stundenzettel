package dev.yooproject.model;

import java.time.Duration;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

public record TimeEntry(LocalTime start, LocalTime end, Duration pause, String project, String activity, EntrySource source) {

    public static final int MAX_PROJECT = 120;
    public static final int MAX_ACTIVITY = 500;

    public TimeEntry {
        start = Objects.requireNonNull(start, "start").truncatedTo(ChronoUnit.MINUTES);
        end = Objects.requireNonNull(end, "end").truncatedTo(ChronoUnit.MINUTES);
        pause = pause == null ? Duration.ZERO : pause;
        project = Text.plain(project, MAX_PROJECT);
        activity = Text.plain(activity, MAX_ACTIVITY);
        source = source == null ? EntrySource.MANUAL : source;

        if (start.equals(end)) {
            throw new IllegalArgumentException("error.entry.sameTime");
        }
        if (pause.isNegative()) {
            throw new IllegalArgumentException("error.entry.negativePause");
        }
        if (pause.compareTo(span(start, end)) >= 0) {
            throw new IllegalArgumentException("error.entry.pauseTooLong");
        }
    }

    public TimeEntry withPause(Duration value) {
        return new TimeEntry(start, end, value, project, activity, source);
    }

    public TimeEntry asManual() {
        return source == EntrySource.MANUAL ? this : new TimeEntry(start, end, pause, project, activity, EntrySource.MANUAL);
    }

    public Duration span() {
        return span(start, end);
    }

    public Duration net() {
        return span().minus(pause);
    }

    public boolean overnight() {
        return end.isBefore(start);
    }

    public int startMinute() {
        return start.getHour() * 60 + start.getMinute();
    }

    public int endMinute() {
        return startMinute() + (int) span().toMinutes();
    }

    private static Duration span(LocalTime start, LocalTime end) {
        var duration = Duration.between(start, end);
        return duration.isNegative() ? duration.plusDays(1) : duration;
    }
}
