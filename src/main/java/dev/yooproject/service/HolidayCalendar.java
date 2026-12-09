package dev.yooproject.service;

import dev.yooproject.model.FederalState;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static dev.yooproject.model.FederalState.*;

public final class HolidayCalendar {

    private static final Set<FederalState> EPIPHANY = EnumSet.of(BW, BY, ST);
    private static final Set<FederalState> CORPUS_CHRISTI = EnumSet.of(BW, BY, HE, NW, RP, SL);
    private static final Set<FederalState> REFORMATION = EnumSet.of(BB, HB, HH, MV, NI, SN, ST, SH, TH);
    private static final Set<FederalState> REFORMATION_SINCE_2018 = EnumSet.of(HB, HH, NI, SH);
    private static final Set<FederalState> ALL_SAINTS = EnumSet.of(BW, BY, NW, RP, SL);

    private final FederalState state;
    private final Map<Integer, Map<LocalDate, String>> years = new HashMap<>();

    public HolidayCalendar(FederalState state) {
        this.state = Objects.requireNonNull(state);
    }

    public FederalState state() {
        return state;
    }

    public Optional<String> nameOf(LocalDate date) {
        return Optional.ofNullable(year(date.getYear()).get(date));
    }

    public boolean isHoliday(LocalDate date) {
        return year(date.getYear()).containsKey(date);
    }

    public Map<LocalDate, String> year(int year) {
        return years.computeIfAbsent(year, this::compute);
    }

    private Map<LocalDate, String> compute(int year) {
        var easter = easterSunday(year);
        var days = new HashMap<LocalDate, String>(32);

        days.put(LocalDate.of(year, 1, 1), "Neujahr");
        if (EPIPHANY.contains(state)) {
            days.put(LocalDate.of(year, 1, 6), "Heilige Drei Könige");
        }
        if ((state == BE && year >= 2019) || (state == MV && year >= 2023)) {
            days.put(LocalDate.of(year, 3, 8), "Frauentag");
        }
        days.put(easter.minusDays(2), "Karfreitag");
        if (state == BB) {
            days.put(easter, "Ostersonntag");
            days.put(easter.plusDays(49), "Pfingstsonntag");
        }
        days.put(easter.plusDays(1), "Ostermontag");
        days.put(LocalDate.of(year, 5, 1), "Tag der Arbeit");
        days.put(easter.plusDays(39), "Christi Himmelfahrt");
        days.put(easter.plusDays(50), "Pfingstmontag");
        if (CORPUS_CHRISTI.contains(state)) {
            days.put(easter.plusDays(60), "Fronleichnam");
        }
        if (state == SL) {
            days.put(LocalDate.of(year, 8, 15), "Mariä Himmelfahrt");
        }
        if (state == TH && year >= 2019) {
            days.put(LocalDate.of(year, 9, 20), "Weltkindertag");
        }
        days.put(LocalDate.of(year, 10, 3), "Tag der Deutschen Einheit");
        if (year == 2017 || (REFORMATION.contains(state) && (year >= 2018 || !REFORMATION_SINCE_2018.contains(state)))) {
            days.put(LocalDate.of(year, 10, 31), "Reformationstag");
        }
        if (ALL_SAINTS.contains(state)) {
            days.put(LocalDate.of(year, 11, 1), "Allerheiligen");
        }
        if (state == SN) {
            days.put(LocalDate.of(year, 11, 22).with(TemporalAdjusters.previousOrSame(DayOfWeek.WEDNESDAY)), "Buß- und Bettag");
        }
        days.put(LocalDate.of(year, 12, 25), "1. Weihnachtstag");
        days.put(LocalDate.of(year, 12, 26), "2. Weihnachtstag");

        return Map.copyOf(days);
    }

    static LocalDate easterSunday(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int n = h + l - 7 * m + 114;
        return LocalDate.of(year, n / 31, n % 31 + 1);
    }
}
