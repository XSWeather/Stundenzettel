package dev.yooproject.service;

import dev.yooproject.model.DeliverySettings;
import dev.yooproject.model.OrgSettings;
import dev.yooproject.storage.AccountData;
import dev.yooproject.testing.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static dev.yooproject.testing.Days.day;
import static dev.yooproject.testing.Days.hm;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Stempeluhr: automatische Pausen, Leerlauf, Tageslimit")
class TimeClockTest {

    private MutableClock clock;
    private Timesheet sheet;
    private OrgSettings org;
    private TimeClock timeClock;
    private final List<String> events = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clock = new MutableClock(LocalDateTime.of(2026, 12, 8, 8, 0));
        sheet = new Timesheet(AccountData.fresh(), "test@firma.de", false, clock);
        org = settings(true, false, 0);
        sheet.dailyLimit(() -> org.dailyLimit());
        timeClock = new TimeClock(sheet, () -> org);
        timeClock.addListener(new TimeClock.Listener() {
            @Override
            public void breakAdded(Duration added) {
                events.add("break " + added.toMinutes());
            }

            @Override
            public void idleDetected(Duration idle) {
                events.add("idle " + idle.toMinutes());
            }

            @Override
            public void returnedFromIdle(Duration idle) {
                events.add("back " + idle.toMinutes());
            }

            @Override
            public void autoStopped(Duration limit) {
                events.add("stopped " + limit.toHours());
            }

            @Override
            public void targetReached(Duration target) {
                events.add("target");
            }
        });
    }

    private static OrgSettings settings(boolean autoBreak, boolean autoStop, int idleMinutes) {
        return new OrgSettings("Test", idleMinutes, autoBreak, autoStop, Duration.ofHours(10),
                DeliverySettings.disabled("secret-for-tests-0123456789abcdef"));
    }

    private void at(int hour, int minute) {
        clock.set(LocalDateTime.of(2026, 12, 8, hour, minute));
    }

    private Duration workedToday() {
        return sheet.day(LocalDate.of(2026, 12, 8)).worked();
    }

    @Test
    @DisplayName("8:30 h ohne Pause → 30 min werden automatisch abgezogen")
    void automaticBreakAfterSixHours() {
        timeClock.clockIn("", "");
        at(16, 30);
        var entry = timeClock.clockOut().orElseThrow();
        assertEquals(Duration.ofMinutes(30), entry.pause());
        assertEquals(Duration.ofHours(8), entry.net());
        assertEquals(List.of("break 30"), events);
    }

    @Test
    @DisplayName("Ohne Pausenautomatik bleibt die volle Zeit stehen")
    void noAutomaticBreakWhenSwitchedOff() {
        org = settings(false, false, 0);
        timeClock.clockIn("", "");
        at(16, 30);
        assertEquals(hm(8, 30), timeClock.clockOut().orElseThrow().net());
        assertTrue(events.isEmpty());
    }

    @Test
    @DisplayName("Genau 6 h → keine Pause nötig")
    void exactlySixHours() {
        timeClock.clockIn("", "");
        at(14, 0);
        assertEquals(Duration.ofHours(6), timeClock.clockOut().orElseThrow().net());
    }

    @Test
    @DisplayName("Selbst genommene Pause von 45 min reicht, nichts wird abgezogen")
    void ownBreakIsEnough() {
        timeClock.clockIn("Website", "Layout");
        at(12, 0);
        timeClock.pause();
        assertEquals(TimeClock.Status.PAUSED, timeClock.status());
        at(12, 45);
        timeClock.resume();
        at(17, 0);
        var entry = timeClock.clockOut().orElseThrow();
        assertEquals(Duration.ofMinutes(45), entry.pause());
        assertEquals(hm(8, 15), entry.net());
        assertEquals("Website", entry.project());
        assertTrue(events.isEmpty());
    }

    @Test
    @DisplayName("Zu kurze eigene Pause (20 min bei 9:40 h) wird auf 45 min ergänzt")
    void shortOwnBreakIsTopped() {
        timeClock.clockIn("", "");
        at(12, 0);
        timeClock.pause();
        at(12, 20);
        timeClock.resume();
        at(18, 0);
        var entry = timeClock.clockOut().orElseThrow();
        assertEquals(Duration.ofMinutes(45), entry.pause());
        assertEquals(hm(9, 15), entry.net());
        assertEquals(List.of("break 25"), events);
    }

    @Test
    @DisplayName("Lücke zu einem früheren Eintrag am selben Tag zählt als Pause")
    void gapToEarlierEntryCounts() {
        sheet.put(day("2026-12-08", "08:00-12:00"));
        at(12, 30);
        timeClock.clockIn("", "");
        at(17, 0);
        timeClock.clockOut();
        assertEquals(hm(8, 30), workedToday());
        assertTrue(events.isEmpty());
    }

    @Test
    @DisplayName("Mehr als 10 h: Eintrag wird beim Tageslimit gekappt")
    void cappedAtDailyLimit() {
        at(6, 0);
        timeClock.clockIn("", "");
        at(18, 30);
        var entry = timeClock.clockOut().orElseThrow();
        assertEquals(Duration.ofMinutes(45), entry.pause(), "more than 9 h → 45 min");
        assertEquals(Duration.ofHours(10), entry.net());
        assertEquals(LocalTime.of(16, 45), entry.end());
    }

    @Test
    @DisplayName("Automatisches Ausstempeln bei Erreichen von 10 h")
    void autoStopAtLimit() {
        org = settings(true, true, 0);
        at(6, 0);
        timeClock.clockIn("", "");
        at(16, 50);
        timeClock.tick();
        assertEquals(TimeClock.Status.OFF, timeClock.status());
        assertEquals(Duration.ofHours(10), workedToday());
        assertTrue(events.contains("stopped 10"), events.toString());
    }

    @Test
    @DisplayName("Leerlauf: nach 10 min automatisch Pause, Rückkehr wird als Pause gewertet")
    void idleBecomesBreak() {
        org = settings(true, false, 10);
        timeClock.clockIn("", "");
        at(8, 15);
        timeClock.tick();
        assertEquals(TimeClock.Status.PAUSED, timeClock.status());
        at(8, 20);
        timeClock.markActivity();
        timeClock.resolveIdle(true);
        at(12, 0);
        var entry = timeClock.clockOut().orElseThrow();
        assertEquals(Duration.ofMinutes(20), entry.pause(), "pause starts at the last activity (08:00)");
        assertEquals(hm(3, 40), entry.net());
        assertEquals(List.of("idle 15", "back 20"), events);
    }

    @Test
    @DisplayName("Leerlauf als Arbeit gewertet → keine Pause")
    void idleCountedAsWork() {
        org = settings(true, false, 10);
        timeClock.clockIn("", "");
        at(8, 15);
        timeClock.tick();
        at(8, 20);
        timeClock.markActivity();
        timeClock.resolveIdle(false);
        at(12, 0);
        assertEquals(Duration.ofHours(4), timeClock.clockOut().orElseThrow().net());
    }

    @Test
    @DisplayName("Vergessen auszustempeln: am nächsten Tag endet der Eintrag um 23:59")
    void staleClockIsClosedAtEndOfDay() {
        at(20, 0);
        timeClock.clockIn("", "");
        clock.set(LocalDateTime.of(2026, 12, 9, 8, 0));
        var entry = timeClock.recoverStale().orElseThrow();
        assertEquals(LocalTime.of(20, 0), entry.start());
        assertEquals(LocalTime.of(23, 59), entry.end());
        assertEquals(TimeClock.Status.OFF, timeClock.status());
        assertEquals(hm(3, 59), sheet.day(LocalDate.of(2026, 12, 8)).worked());
    }

    @Test
    @DisplayName("Laufende Zeit wird live mitgezählt")
    void runningTimeCountsToday() {
        sheet.put(day("2026-12-08", "06:00-07:00"));
        timeClock.clockIn("", "");
        at(9, 30);
        assertEquals(hm(1, 30), timeClock.runningNet());
        assertEquals(hm(2, 30), timeClock.netToday());
    }

    @Test
    void cannotClockInIntoSubmittedMonth() {
        sheet.submit(YearMonth.of(2026, 12));
        assertThrows(LockedException.class, () -> timeClock.clockIn("", ""));
    }
}
