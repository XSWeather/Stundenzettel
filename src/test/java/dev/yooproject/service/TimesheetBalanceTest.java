package dev.yooproject.service;

import dev.yooproject.model.Contract;
import dev.yooproject.model.DayType;
import dev.yooproject.model.FederalState;
import dev.yooproject.model.Preferences;
import dev.yooproject.storage.AccountData;
import dev.yooproject.testing.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static dev.yooproject.testing.Days.day;
import static dev.yooproject.testing.Days.hm;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Soll, Ist, Saldo und Überstunden")
class TimesheetBalanceTest {

    private MutableClock clock;
    private Timesheet sheet;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(LocalDateTime.of(2026, 12, 31, 18, 0));
        sheet = sheet(Contract.standard());
    }

    private Timesheet sheet(Contract contract) {
        var data = new AccountData(contract, Preferences.defaults(), List.of(), Map.of(), List.of(), null);
        return new Timesheet(data, "test@firma.de", false, clock);
    }

    private static LocalDate d(String date) {
        return LocalDate.parse(date);
    }

    @Test
    @DisplayName("Dezember 2026 in NRW: 22 Arbeitstage (25.12. ist Feiertag) = 176 h Soll")
    void monthlyTargetSkipsWeekendsAndHolidays() {
        var month = sheet.summarize(d("2026-12-01"), d("2026-12-31"));
        assertEquals(Duration.ofHours(176), month.target());
        assertEquals(Duration.ZERO, month.worked());
        assertEquals(Duration.ofHours(-176), month.balance());
        assertFalse(sheet.isWorkingDay(d("2026-12-25")));
        assertFalse(sheet.isWorkingDay(d("2026-12-05")), "Saturday");
        assertTrue(sheet.isWorkingDay(d("2026-12-24")));
    }

    @Test
    @DisplayName("9 h statt 8 h → +1 h Überstunde")
    void overtimeOnOneDay() {
        sheet.put(day("2026-12-01", "08:00-12:00", "12:30-17:30"));
        var summary = sheet.summarize(d("2026-12-01"), d("2026-12-01"));
        assertEquals(Duration.ofHours(8), summary.target());
        assertEquals(Duration.ofHours(9), summary.worked());
        assertEquals(Duration.ofHours(1), summary.balance());
    }

    @Test
    @DisplayName("Woche mit Urlaub und Krankheit: Soll sinkt je Tag um 8 h")
    void vacationAndSickReduceTarget() {
        sheet.put(day("2026-12-07", "08:00-16:30/30"));
        sheet.put(day("2026-12-08", DayType.VACATION));
        sheet.put(day("2026-12-09", DayType.SICK));
        sheet.put(day("2026-12-10", "08:00-12:00", "12:30-18:00"));
        sheet.put(day("2026-12-11", "08:00-14:00"));
        var week = sheet.summarize(d("2026-12-07"), d("2026-12-11"));
        assertEquals(Duration.ofHours(24), week.target());
        assertEquals(hm(8, 0).plus(hm(9, 30)).plus(hm(6, 0)), week.worked());
        assertEquals(Duration.ofMinutes(-30), week.balance());
        assertEquals(1, week.vacationDays());
        assertEquals(1, week.sickDays());
    }

    @Test
    @DisplayName("Gleittag senkt das Soll nicht – er wird vom Zeitkonto abgebaut")
    void flexDayUsesBalance() {
        sheet.put(day("2026-12-14", DayType.FLEX_DAY));
        var summary = sheet.summarize(d("2026-12-14"), d("2026-12-14"));
        assertEquals(Duration.ofHours(8), summary.target());
        assertEquals(Duration.ofHours(-8), summary.balance());
    }

    @Test
    @DisplayName("Arbeit am Samstag oder Feiertag zählt voll als Überstunden")
    void workOnWeekendOrHolidayIsOvertime() {
        sheet.put(day("2026-12-05", "10:00-14:00"));
        sheet.put(day("2026-12-25", "09:00-11:00"));
        assertEquals(Duration.ofHours(4), sheet.summarize(d("2026-12-05"), d("2026-12-05")).balance());
        assertEquals(Duration.ofHours(2), sheet.summarize(d("2026-12-25"), d("2026-12-25")).balance());
        assertEquals(Duration.ZERO, sheet.target(d("2026-12-25")));
    }

    @Test
    @DisplayName("Urlaub am Feiertag zählt nicht als Urlaubstag")
    void vacationOnHolidayIsNotCounted() {
        sheet.put(day("2026-12-25", DayType.VACATION));
        var summary = sheet.summarize(d("2026-12-25"), d("2026-12-25"));
        assertEquals(0, summary.vacationDays());
        assertEquals(Duration.ZERO, summary.target());
    }

    @Test
    @DisplayName("Zeitkonto: Saldo ab dem ersten Eintrag bis zum Stichtag")
    void accountBalanceStartsAtFirstEntry() {
        assertEquals(Duration.ZERO, sheet.accountBalance(d("2026-12-31")), "no entries yet");
        sheet.put(day("2026-12-01", "08:00-12:00", "12:30-17:30"));
        sheet.put(day("2026-12-02", "08:00-12:00", "12:30-16:00"));
        sheet.put(day("2026-12-03", "08:00-12:00", "12:30-16:30"));
        assertEquals(Duration.ofMinutes(30), sheet.accountBalance(d("2026-12-03")));
        assertEquals(Duration.ofMinutes(30 - 8 * 60), sheet.accountBalance(d("2026-12-04")), "Friday not worked");
        assertEquals(Duration.ZERO, sheet.accountBalance(d("2026-11-30")), "before the first entry");
    }

    @Test
    @DisplayName("Teilzeit 20 h an Mo–Mi: 6:40 h pro Tag")
    void partTimeContract() {
        var partTime = new Contract(Duration.ofHours(20), EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY), 15, FederalState.NW);
        var part = sheet(partTime);
        assertEquals(hm(6, 40), part.target(d("2026-12-07")));
        assertEquals(Duration.ZERO, part.target(d("2026-12-10")), "Thursday is not a work day");
        assertEquals(hm(20, 0), part.summarize(d("2026-12-07"), d("2026-12-13")).target());
    }

    @Test
    @DisplayName("Bayern: 6. Januar ist Feiertag, in NRW nicht")
    void federalStateChangesTarget() {
        var bavaria = sheet(new Contract(Duration.ofHours(40), EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), 30,
                FederalState.BY));
        var tuesday = d("2026-01-06");
        assertEquals(Duration.ZERO, bavaria.target(tuesday));
        assertEquals(Duration.ofHours(8), sheet.target(tuesday));
    }

    @Test
    @DisplayName("Abgegebener Monat ist gesperrt, nach Wiederöffnen wieder bearbeitbar")
    void submittedMonthIsLocked() {
        sheet.put(day("2026-11-02", "08:00-16:30/30"));
        sheet.submit(YearMonth.of(2026, 11));
        assertFalse(sheet.isEditable(d("2026-11-03")));
        assertThrows(LockedException.class, () -> sheet.put(day("2026-11-03", "08:00-16:00")));
        sheet.reopen(YearMonth.of(2026, 11));
        sheet.put(day("2026-11-03", "08:00-16:00"));
        assertEquals(hm(16, 0), sheet.summarize(d("2026-11-02"), d("2026-11-03")).worked());
    }

    @Test
    @DisplayName("Rückgängig und Wiederholen stellen den Saldo wieder her")
    void undoRestoresBalance() {
        sheet.put(day("2026-12-01", "08:00-18:00"));
        assertEquals(Duration.ofHours(2), sheet.summarize(d("2026-12-01"), d("2026-12-01")).balance());
        sheet.undo();
        assertEquals(Duration.ofHours(-8), sheet.summarize(d("2026-12-01"), d("2026-12-01")).balance());
        sheet.redo();
        assertEquals(Duration.ofHours(2), sheet.summarize(d("2026-12-01"), d("2026-12-01")).balance());
    }

    @Test
    @DisplayName("Tageslimit: mehr als 10 h werden nicht gespeichert")
    void dailyLimitBlocksMoreThanTenHours() {
        sheet.dailyLimit(() -> Duration.ofHours(10));
        var error = assertThrows(IllegalArgumentException.class, () -> sheet.put(day("2026-12-01", "06:00-17:30/30")));
        assertEquals("error.entry.overLimit", error.getMessage());
        sheet.put(day("2026-12-01", "06:00-16:30/30"));
        assertEquals(Duration.ofHours(10), sheet.day(d("2026-12-01")).worked());
    }
}
