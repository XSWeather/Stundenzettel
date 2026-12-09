package dev.yooproject.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.LocalTime;

import static dev.yooproject.testing.Days.entry;
import static dev.yooproject.testing.Days.hm;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Zeiteintrag: Dauer und Pausen")
class TimeEntryTest {

    @ParameterizedTest(name = "{0}–{1} mit {2} min Pause = {3} min netto")
    @CsvSource({
            "08:00, 12:00,  0, 240",
            "08:00, 16:30, 30, 480",
            "07:45, 16:15, 45, 465",
            "09:00, 09:01,  0,   1",
            "22:00, 06:00, 30, 450",
            "23:30, 00:15,  0,  45"
    })
    void netDurationIsSpanMinusPause(LocalTime start, LocalTime end, long pause, long expectedNet) {
        var entry = new TimeEntry(start, end, Duration.ofMinutes(pause), "", "", EntrySource.MANUAL);
        assertEquals(expectedNet, entry.net().toMinutes());
        assertEquals(expectedNet + pause, entry.span().toMinutes());
    }

    @Test
    @DisplayName("Nachtschicht über Mitternacht wird erkannt und endet nach dem Start")
    void overnightShift() {
        var night = entry("22:00-06:00");
        assertTrue(night.overnight());
        assertEquals(hm(8, 0), night.span());
        assertEquals(22 * 60, night.startMinute());
        assertEquals(22 * 60 + 480, night.endMinute());
        assertFalse(entry("08:00-17:00").overnight());
    }

    @Test
    @DisplayName("Sekunden werden auf volle Minuten abgeschnitten")
    void secondsAreTruncated() {
        var entry = new TimeEntry(LocalTime.of(8, 0, 59), LocalTime.of(12, 30, 59), null, "", "", null);
        assertEquals(LocalTime.of(8, 0), entry.start());
        assertEquals(LocalTime.of(12, 30), entry.end());
        assertEquals(Duration.ZERO, entry.pause());
        assertEquals(EntrySource.MANUAL, entry.source());
        assertEquals(270, entry.net().toMinutes());
    }

    @Test
    void sameStartAndEndIsRejected() {
        var error = assertThrows(IllegalArgumentException.class, () -> entry("08:00-08:00"));
        assertEquals("error.entry.sameTime", error.getMessage());
    }

    @Test
    void negativePauseIsRejected() {
        var error = assertThrows(IllegalArgumentException.class,
                () -> new TimeEntry(LocalTime.of(8, 0), LocalTime.of(9, 0), Duration.ofMinutes(-1), "", "", null));
        assertEquals("error.entry.negativePause", error.getMessage());
    }

    @Test
    @DisplayName("Pause darf nicht so lang wie der Eintrag sein, eine Minute weniger geht")
    void pauseMustBeShorterThanSpan() {
        var error = assertThrows(IllegalArgumentException.class, () -> entry("08:00-09:00/60"));
        assertEquals("error.entry.pauseTooLong", error.getMessage());
        assertEquals(1, entry("08:00-09:00/59").net().toMinutes());
    }

    @Test
    void manualCopyKeepsTimes() {
        var clocked = new TimeEntry(LocalTime.of(8, 0), LocalTime.of(9, 0), null, "P", "A", EntrySource.CLOCK);
        var manual = clocked.asManual();
        assertEquals(EntrySource.MANUAL, manual.source());
        assertEquals(clocked.net(), manual.net());
        assertEquals(hm(0, 45), clocked.withPause(Duration.ofMinutes(15)).net());
    }
}
