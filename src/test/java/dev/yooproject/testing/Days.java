package dev.yooproject.testing;

import dev.yooproject.model.DayType;
import dev.yooproject.model.EntrySource;
import dev.yooproject.model.TimeEntry;
import dev.yooproject.model.WorkDay;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;

/** Short notation for test data: {@code day("2026-12-01", "08:00-12:00", "12:30-17:00/15")}. */
public final class Days {

    private Days() {
    }

    /** "HH:mm-HH:mm" with an optional "/minutes" pause, e.g. "08:00-16:30/30". */
    public static TimeEntry entry(String spec) {
        return entry(spec, "");
    }

    public static TimeEntry entry(String spec, String project) {
        var pause = 0;
        var range = spec;
        int slash = spec.indexOf('/');
        if (slash > 0) {
            pause = Integer.parseInt(spec.substring(slash + 1));
            range = spec.substring(0, slash);
        }
        var parts = range.split("-");
        return new TimeEntry(LocalTime.parse(parts[0]), LocalTime.parse(parts[1]), Duration.ofMinutes(pause),
                project, "", EntrySource.MANUAL);
    }

    public static WorkDay day(String date, String... entries) {
        return day(date, DayType.WORK, entries);
    }

    public static WorkDay day(String date, DayType type, String... entries) {
        var list = new ArrayList<TimeEntry>();
        for (var spec : entries) {
            list.add(entry(spec));
        }
        return new WorkDay(LocalDate.parse(date), type, list, "");
    }

    public static Duration hm(int hours, int minutes) {
        return Duration.ofHours(hours).plusMinutes(minutes);
    }
}
