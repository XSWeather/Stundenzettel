package dev.yooproject.service;

import dev.yooproject.service.WorkTimeRules.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.List;

import static dev.yooproject.testing.Days.day;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Pausen und Höchstarbeitszeit nach ArbZG")
class WorkTimeRulesTest {

    private static final Duration TEN_HOURS = Duration.ofHours(10);

    @ParameterizedTest(name = "{0} min gearbeitet → {1} min Pause nötig")
    @CsvSource({
            "0, 0", "300, 0", "359, 0",
            "360, 0",
            "361, 30", "480, 30", "540, 30",
            "541, 45", "600, 45", "720, 45"
    })
    @DisplayName("§ 4 ArbZG: mehr als 6 h → 30 min, mehr als 9 h → 45 min")
    void requiredBreak(long workedMinutes, long breakMinutes) {
        assertEquals(breakMinutes, WorkTimeRules.requiredBreakMinutes(Duration.ofMinutes(workedMinutes)));
    }

    @Test
    @DisplayName("Lücke zwischen Einträgen zählt ab 15 Minuten als Pause")
    void gapsOfFifteenMinutesCount() {
        assertEquals(30, WorkTimeRules.breakMinutes(day("2026-12-01", "08:00-12:00", "12:30-16:30")));
        assertEquals(15, WorkTimeRules.breakMinutes(day("2026-12-01", "08:00-12:00", "12:15-16:30")));
        assertEquals(0, WorkTimeRules.breakMinutes(day("2026-12-01", "08:00-12:00", "12:10-16:30")),
                "10 min sind nach § 4 Satz 2 ArbZG keine Ruhepause");
    }

    @Test
    void explicitPauseAndGapsAddUp() {
        var day = day("2026-12-01", "08:00-12:00/15", "12:30-15:00", "15:20-18:00/10");
        assertEquals(15 + 30 + 20 + 10, WorkTimeRules.breakMinutes(day));
    }

    @Test
    void overlapIsDetectedButTouchingIsFine() {
        assertTrue(WorkTimeRules.hasOverlap(day("2026-12-01", "08:00-12:00", "11:30-14:00")));
        assertFalse(WorkTimeRules.hasOverlap(day("2026-12-01", "08:00-12:00", "12:00-14:00")));
        assertTrue(WorkTimeRules.hasOverlap(day("2026-12-01", "08:00-17:00", "09:00-10:00")),
                "an entry inside another one");
    }

    @Test
    @DisplayName("9 h am Stück ohne Pause → Pausenverstoß (30 min ab 6 h)")
    void nineHoursWithoutBreak() {
        var issues = WorkTimeRules.check(day("2026-12-01", "08:00-17:00"), TEN_HOURS);
        assertEquals(List.of(new WorkTimeRules.Issue(Kind.SHORT_BREAK, 30, 6)), issues);
    }

    @Test
    @DisplayName("9:30 h mit nur 30 min Pause → 45 min nötig")
    void moreThanNineHoursNeedFortyFive() {
        var issues = WorkTimeRules.check(day("2026-12-01", "07:00-12:00", "12:30-17:00"), TEN_HOURS);
        assertEquals(List.of(new WorkTimeRules.Issue(Kind.SHORT_BREAK, 45, 9)), issues);
    }

    @Test
    void correctDayHasNoIssues() {
        assertTrue(WorkTimeRules.check(day("2026-12-01", "08:00-12:00", "12:30-16:30"), TEN_HOURS).isEmpty());
        assertTrue(WorkTimeRules.check(day("2026-12-01"), TEN_HOURS).isEmpty());
        assertTrue(WorkTimeRules.check(day("2026-12-01", "08:00-14:00"), TEN_HOURS).isEmpty(),
                "exactly 6 h need no break");
    }

    @Test
    @DisplayName("Mehr als 10 h → Höchstarbeitszeit überschritten")
    void overDailyLimit() {
        var issues = WorkTimeRules.check(day("2026-12-01", "06:00-12:00", "12:45-17:45"), TEN_HOURS);
        assertEquals(List.of(new WorkTimeRules.Issue(Kind.OVER_LIMIT, 10, 0)), issues);
    }

    @Test
    void severalIssuesAtOnce() {
        var issues = WorkTimeRules.check(day("2026-12-01", "06:00-17:00", "16:00-18:00"), TEN_HOURS);
        assertEquals(List.of(Kind.OVERLAP, Kind.SHORT_BREAK, Kind.OVER_LIMIT),
                issues.stream().map(WorkTimeRules.Issue::kind).toList());
    }
}
