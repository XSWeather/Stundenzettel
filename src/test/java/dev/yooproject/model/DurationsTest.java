package dev.yooproject.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DurationsTest {

    @ParameterizedTest
    @CsvSource({"0, 0:00", "5, 0:05", "90, 1:30", "480, 8:00", "6000, 100:00", "-90, −1:30", "-5, −0:05"})
    void format(long minutes, String expected) {
        assertEquals(expected, Durations.format(Duration.ofMinutes(minutes)));
    }

    @ParameterizedTest
    @CsvSource({"0, 0:00", "45, +0:45", "-45, −0:45", "125, +2:05"})
    void signedShowsPlusForOvertime(long minutes, String expected) {
        assertEquals(expected, Durations.signed(Duration.ofMinutes(minutes)));
    }

    @Test
    void clockShowsSecondsAndNeverNegative() {
        assertEquals("1:02:05", Durations.clock(Duration.ofSeconds(3725)));
        assertEquals("0:00:00", Durations.clock(Duration.ofSeconds(-30)));
        assertEquals("10:00:00", Durations.clock(Duration.ofHours(10)));
    }

    @ParameterizedTest
    @CsvSource(value = {"450; 7,50", "485; 8,08", "0; 0,00", "-30; -0,50"}, delimiter = ';')
    void decimalHoursForPayroll(long minutes, String expected) {
        assertEquals(expected, Durations.decimal(Duration.ofMinutes(minutes)));
    }
}
