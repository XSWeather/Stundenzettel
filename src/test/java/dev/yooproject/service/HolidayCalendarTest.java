package dev.yooproject.service;

import dev.yooproject.model.FederalState;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Gesetzliche Feiertage")
class HolidayCalendarTest {

    @ParameterizedTest(name = "Ostersonntag {0} = {1}")
    @CsvSource({"2024, 2024-03-31", "2025, 2025-04-20", "2026, 2026-04-05", "2027, 2027-03-28", "2038, 2038-04-25",
            "2285, 2285-03-22"})
    void easterSunday(int year, LocalDate expected) {
        assertEquals(expected, HolidayCalendar.easterSunday(year));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({
            "2026-01-01, Neujahr", "2026-04-03, Karfreitag", "2026-04-06, Ostermontag", "2026-05-01, Tag der Arbeit",
            "2026-05-14, Christi Himmelfahrt", "2026-05-25, Pfingstmontag", "2026-06-04, Fronleichnam",
            "2026-10-03, Tag der Deutschen Einheit", "2026-11-01, Allerheiligen", "2026-12-25, 1. Weihnachtstag",
            "2026-12-26, 2. Weihnachtstag"
    })
    @DisplayName("Nordrhein-Westfalen 2026")
    void northRhineWestphalia2026(LocalDate date, String name) {
        assertEquals(name, new HolidayCalendar(FederalState.NW).nameOf(date).orElse("–"));
    }

    @Test
    void nrwHasElevenHolidaysIn2026() {
        assertEquals(11, new HolidayCalendar(FederalState.NW).year(2026).size());
    }

    @ParameterizedTest
    @EnumSource(FederalState.class)
    @DisplayName("Bundesweite Feiertage gelten überall")
    void nationwideHolidays(FederalState state) {
        var calendar = new HolidayCalendar(state);
        for (var date : new String[]{"2026-01-01", "2026-04-03", "2026-04-06", "2026-05-01", "2026-05-14", "2026-05-25",
                "2026-10-03", "2026-12-25", "2026-12-26"}) {
            assertTrue(calendar.isHoliday(LocalDate.parse(date)), state + " " + date);
        }
        assertFalse(calendar.isHoliday(LocalDate.parse("2026-12-24")), "Heiligabend ist kein gesetzlicher Feiertag");
    }

    @Test
    void regionalHolidays() {
        var epiphany = LocalDate.of(2026, 1, 6);
        assertTrue(new HolidayCalendar(FederalState.BY).isHoliday(epiphany));
        assertFalse(new HolidayCalendar(FederalState.NW).isHoliday(epiphany));

        var womensDay = LocalDate.of(2026, 3, 8);
        assertTrue(new HolidayCalendar(FederalState.BE).isHoliday(womensDay));
        assertFalse(new HolidayCalendar(FederalState.MV).isHoliday(LocalDate.of(2022, 3, 8)), "MV erst ab 2023");
        assertTrue(new HolidayCalendar(FederalState.MV).isHoliday(LocalDate.of(2023, 3, 8)));

        var reformation = LocalDate.of(2026, 10, 31);
        assertTrue(new HolidayCalendar(FederalState.NI).isHoliday(reformation));
        assertFalse(new HolidayCalendar(FederalState.NI).isHoliday(LocalDate.of(2016, 10, 31)), "NI erst ab 2018");
        assertTrue(new HolidayCalendar(FederalState.NW).isHoliday(LocalDate.of(2017, 10, 31)), "2017 bundesweit");
        assertFalse(new HolidayCalendar(FederalState.NW).isHoliday(reformation));
    }

    @ParameterizedTest(name = "Buß- und Bettag {0} = {1}")
    @CsvSource({"2024, 2024-11-20", "2025, 2025-11-19", "2026, 2026-11-18", "2027, 2027-11-17", "2028, 2028-11-22"})
    @DisplayName("Sachsen: Mittwoch vor dem 23. November")
    void repentanceDayInSaxony(int year, LocalDate expected) {
        var calendar = new HolidayCalendar(FederalState.SN);
        assertEquals("Buß- und Bettag", calendar.nameOf(expected).orElse("–"));
        assertEquals(1, calendar.year(year).values().stream().filter("Buß- und Bettag"::equals).count());
    }
}
