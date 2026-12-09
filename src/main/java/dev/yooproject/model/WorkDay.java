package dev.yooproject.model;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record WorkDay(LocalDate date, DayType type, List<TimeEntry> entries, String note) {

    private static final Comparator<TimeEntry> CHRONOLOGICAL =
            Comparator.comparing(TimeEntry::start).thenComparing(TimeEntry::end);

    public WorkDay {
        Objects.requireNonNull(date, "date");
        type = type == null ? DayType.WORK : type;
        entries = entries == null || entries.isEmpty() ? List.of() : entries.stream().sorted(CHRONOLOGICAL).toList();
        note = note == null ? "" : note.strip();
    }

    public static WorkDay empty(LocalDate date) {
        return new WorkDay(date, DayType.WORK, List.of(), "");
    }

    public boolean isBlank() {
        return type == DayType.WORK && entries.isEmpty() && note.isEmpty();
    }

    public Duration worked() {
        long seconds = 0;
        for (var entry : entries) {
            seconds += entry.net().toSeconds();
        }
        return Duration.ofSeconds(seconds);
    }

    public Duration pauses() {
        long seconds = 0;
        for (var entry : entries) {
            seconds += entry.pause().toSeconds();
        }
        return Duration.ofSeconds(seconds);
    }

    public Optional<LocalTime> begin() {
        return entries.isEmpty() ? Optional.empty() : Optional.of(entries.getFirst().start());
    }

    public Optional<LocalTime> finish() {
        return entries.isEmpty() ? Optional.empty() : Optional.of(entries.getLast().end());
    }

    public WorkDay withType(DayType type) {
        return new WorkDay(date, type, entries, note);
    }

    public WorkDay withNote(String note) {
        return new WorkDay(date, type, entries, note);
    }

    public WorkDay withEntries(List<TimeEntry> entries) {
        return new WorkDay(date, type, entries, note);
    }

    public WorkDay on(LocalDate other) {
        return new WorkDay(other, type, entries, note);
    }

    public WorkDay plus(TimeEntry entry) {
        var list = new ArrayList<>(entries);
        list.add(entry);
        return withEntries(list);
    }

    public WorkDay replace(int index, TimeEntry entry) {
        var list = new ArrayList<>(entries);
        list.set(index, entry);
        return withEntries(list);
    }
}
