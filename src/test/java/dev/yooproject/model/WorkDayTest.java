package dev.yooproject.model;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;

import static dev.yooproject.testing.Days.day;
import static dev.yooproject.testing.Days.hm;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkDayTest {

    @Test
    void workedIsSumOfNetTimes() {
        var day = day("2026-12-01", "08:00-12:00", "12:30-17:00/15");
        assertEquals(hm(8, 15), day.worked());
        assertEquals(Duration.ofMinutes(15), day.pauses());
        assertEquals(LocalTime.of(8, 0), day.begin().orElseThrow());
        assertEquals(LocalTime.of(17, 0), day.finish().orElseThrow());
    }

    @Test
    void emptyDayIsBlankAndZero() {
        var day = WorkDay.empty(LocalDate.of(2026, 12, 1));
        assertTrue(day.isBlank());
        assertEquals(Duration.ZERO, day.worked());
        assertTrue(day.begin().isEmpty());
    }

    @Test
    void vacationWithoutEntriesIsNotBlank() {
        assertFalse(day("2026-12-01", DayType.VACATION).isBlank());
    }

    @Test
    void addingAndReplacingEntries() {
        var day = day("2026-12-01", "08:00-12:00");
        var more = day.plus(dev.yooproject.testing.Days.entry("13:00-15:00"));
        assertEquals(hm(6, 0), more.worked());
        var changed = more.replace(1, dev.yooproject.testing.Days.entry("13:00-14:00"));
        assertEquals(hm(5, 0), changed.worked());
        assertEquals(hm(4, 0), day.worked(), "the original day is not modified");
    }
}
