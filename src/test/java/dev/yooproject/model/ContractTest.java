package dev.yooproject.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.DayOfWeek;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ContractTest {

    @ParameterizedTest(name = "{0} min pro Woche an {1} Tagen = {2} min pro Tag")
    @CsvSource({"2400, 5, 480", "2310, 5, 462", "2400, 4, 600", "1200, 2, 600", "1170, 3, 390"})
    void dailyTargetIsWeeklyDividedByWorkDays(long weeklyMinutes, int days, long dailyMinutes) {
        var workDays = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.of(days));
        var contract = new Contract(Duration.ofMinutes(weeklyMinutes), workDays, 30, FederalState.NW);
        assertEquals(dailyMinutes, contract.dailyTarget().toMinutes());
    }

    @Test
    void standardIsFortyHoursMondayToFriday() {
        var standard = Contract.standard();
        assertEquals(Duration.ofHours(8), standard.dailyTarget());
        assertEquals(30, standard.vacationDays());
    }

    @Test
    void invalidContractsAreRejected() {
        var week = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
        assertEquals("error.contract.weekly", assertThrows(IllegalArgumentException.class,
                () -> new Contract(Duration.ZERO, week, 30, FederalState.NW)).getMessage());
        assertEquals("error.contract.weekly", assertThrows(IllegalArgumentException.class,
                () -> new Contract(Duration.ofHours(81), week, 30, FederalState.NW)).getMessage());
        assertEquals("error.contract.workdays", assertThrows(IllegalArgumentException.class,
                () -> new Contract(Duration.ofHours(40), Set.of(), 30, FederalState.NW)).getMessage());
        assertEquals("error.contract.vacation", assertThrows(IllegalArgumentException.class,
                () -> new Contract(Duration.ofHours(40), week, -1, FederalState.NW)).getMessage());
    }
}
