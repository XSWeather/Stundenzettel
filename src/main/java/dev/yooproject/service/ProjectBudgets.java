package dev.yooproject.service;

import dev.yooproject.model.ClockState;
import dev.yooproject.model.Structure;
import dev.yooproject.model.User;
import dev.yooproject.model.WorkDay;
import dev.yooproject.storage.AccountData;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Currency;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Adds up the time booked on each project by everybody and compares it with the project budget.
 *
 * <p>Entries are matched by project name (and earlier names after a rename), case-insensitively. A clock that
 * is running right now counts as well, so the numbers do not jump at clock-out.</p>
 */
public final class ProjectBudgets {

    public static final double WARNING_RATIO = 0.8;

    public enum Level { NO_LIMIT, OK, WARNING, EXCEEDED }

    /** The time of one person, as read from their account file. */
    public record Account(User user, AccountData data) {
    }

    public record Usage(Structure.Project project, Duration spent, Duration running, Map<String, Duration> byUser,
                        NavigableMap<YearMonth, Duration> byMonth, Duration last30Days, LocalDate firstDay,
                        LocalDate lastDay, int entries) {

        public Duration total() {
            return spent.plus(running);
        }

        public long costCents() {
            if (!project.isPriced()) {
                return 0;
            }
            return BigDecimal.valueOf(total().toMinutes()).multiply(BigDecimal.valueOf(project.rateCents()))
                    .divide(BigDecimal.valueOf(60), 0, RoundingMode.HALF_UP).longValueExact();
        }

        /** Share of the hour budget used, or -1 without an hour budget. */
        public double hourRatio() {
            return project.hasHourBudget() ? ratio(total().toMinutes(), project.hourBudget().toMinutes()) : -1;
        }

        /** Share of the money budget used, or -1 when there is no money budget or no hourly rate. */
        public double moneyRatio() {
            return project.hasMoneyBudget() && project.isPriced() ? ratio(costCents(), project.budgetCents()) : -1;
        }

        public double worstRatio() {
            return Math.max(hourRatio(), moneyRatio());
        }

        public Level level() {
            double ratio = worstRatio();
            if (ratio < 0) {
                return Level.NO_LIMIT;
            }
            return ratio >= 1 ? Level.EXCEEDED : ratio >= WARNING_RATIO ? Level.WARNING : Level.OK;
        }

        /** Hours left under the stricter limit; negative when over budget; empty without any limit. */
        public Optional<Duration> remaining() {
            var limit = project.effectiveHourLimit();
            return limit.isZero() ? Optional.empty() : Optional.of(limit.minus(total()));
        }

        public long remainingCents() {
            return project.budgetCents() - costCents();
        }

        /** Hours per working day at the pace of the last 30 days. */
        public double dailyPaceHours() {
            return last30Days.toMinutes() / 60.0 / 30.0;
        }

        /** Day on which the budget runs out at the pace of the last 30 days. */
        public Optional<LocalDate> runsOutOn(LocalDate today) {
            var left = remaining().orElse(null);
            if (left == null) {
                return Optional.empty();
            }
            if (left.isNegative() || left.isZero()) {
                return Optional.of(today);
            }
            double pacePerDay = last30Days.toMinutes() / 30.0;
            if (pacePerDay <= 0.01) {
                return Optional.empty();
            }
            long days = (long) Math.ceil(left.toMinutes() / pacePerDay);
            return days > 365L * 50 ? Optional.empty() : Optional.of(today.plusDays(days));
        }

        /** Hours expected at the deadline when the current pace continues. */
        public Optional<Duration> forecastAtDeadline(LocalDate today) {
            var deadline = project.deadline();
            if (deadline == null || deadline.isBefore(today)) {
                return Optional.empty();
            }
            long days = ChronoUnit.DAYS.between(today, deadline);
            long extra = Math.round(last30Days.toMinutes() / 30.0 * days);
            return Optional.of(total().plusMinutes(extra));
        }

        private static double ratio(long used, long limit) {
            return limit <= 0 ? -1 : (double) used / limit;
        }
    }

    public record Report(List<Usage> projects, Duration unassigned, Map<String, Duration> unknownProjects,
                         List<String> unreadable) {

        public Optional<Usage> of(String projectId) {
            return projects.stream().filter(u -> u.project().id().equals(projectId)).findFirst();
        }

        public long countAt(Level level) {
            return projects.stream().filter(u -> !u.project().archived() && u.level() == level).count();
        }
    }

    private ProjectBudgets() {
    }

    public static Report compute(Structure structure, Collection<Account> accounts, List<String> unreadable,
                                 LocalDateTime now) {
        var today = now.toLocalDate();
        var from30 = today.minusDays(29);
        var projects = structure.sortedProjects();
        var spent = new HashMap<String, Long>();
        var running = new HashMap<String, Long>();
        var byUser = new HashMap<String, Map<String, Long>>();
        var byMonth = new HashMap<String, TreeMap<YearMonth, Long>>();
        var last30 = new HashMap<String, Long>();
        var first = new HashMap<String, LocalDate>();
        var last = new HashMap<String, LocalDate>();
        var count = new HashMap<String, Integer>();
        long unassigned = 0;
        var unknown = new TreeMap<String, Long>(String.CASE_INSENSITIVE_ORDER);

        for (var account : accounts) {
            var userId = account.user().id();
            for (WorkDay day : account.data().days()) {
                for (var entry : day.entries()) {
                    long minutes = entry.net().toMinutes();
                    if (minutes <= 0) {
                        continue;
                    }
                    var project = match(projects, entry.project());
                    if (project == null) {
                        if (entry.project().isEmpty()) {
                            unassigned += minutes;
                        } else {
                            unknown.merge(entry.project(), minutes, Long::sum);
                        }
                        continue;
                    }
                    var id = project.id();
                    spent.merge(id, minutes, Long::sum);
                    byUser.computeIfAbsent(id, k -> new HashMap<>()).merge(userId, minutes, Long::sum);
                    byMonth.computeIfAbsent(id, k -> new TreeMap<>()).merge(YearMonth.from(day.date()), minutes, Long::sum);
                    if (!day.date().isBefore(from30) && !day.date().isAfter(today)) {
                        last30.merge(id, minutes, Long::sum);
                    }
                    first.merge(id, day.date(), (a, b) -> a.isBefore(b) ? a : b);
                    last.merge(id, day.date(), (a, b) -> a.isAfter(b) ? a : b);
                    count.merge(id, 1, Integer::sum);
                }
            }
            ClockState clock = account.data().clock();
            if (clock != null) {
                var project = match(projects, clock.project());
                if (project != null) {
                    long minutes = clock.netAt(now).toMinutes();
                    running.merge(project.id(), minutes, Long::sum);
                    byUser.computeIfAbsent(project.id(), k -> new HashMap<>()).merge(userId, minutes, Long::sum);
                    last30.merge(project.id(), minutes, Long::sum);
                    last.merge(project.id(), today, (a, b) -> a.isAfter(b) ? a : b);
                } else if (clock.project().isEmpty()) {
                    unassigned += clock.netAt(now).toMinutes();
                }
            }
        }

        var usages = new ArrayList<Usage>(projects.size());
        for (var project : projects) {
            var id = project.id();
            var users = new LinkedHashMap<String, Duration>();
            byUser.getOrDefault(id, Map.of()).entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .forEach(e -> users.put(e.getKey(), Duration.ofMinutes(e.getValue())));
            var months = new TreeMap<YearMonth, Duration>();
            byMonth.getOrDefault(id, new TreeMap<>()).forEach((m, v) -> months.put(m, Duration.ofMinutes(v)));
            usages.add(new Usage(project, Duration.ofMinutes(spent.getOrDefault(id, 0L)),
                    Duration.ofMinutes(running.getOrDefault(id, 0L)), Collections.unmodifiableMap(users),
                    Collections.unmodifiableNavigableMap(months), Duration.ofMinutes(last30.getOrDefault(id, 0L)),
                    first.get(id), last.get(id), count.getOrDefault(id, 0)));
        }
        var unknownDurations = new LinkedHashMap<String, Duration>();
        unknown.forEach((k, v) -> unknownDurations.put(k, Duration.ofMinutes(v)));
        return new Report(List.copyOf(usages), Duration.ofMinutes(unassigned),
                Collections.unmodifiableMap(unknownDurations), List.copyOf(unreadable));
    }

    /** Projects sorted so that the ones needing attention come first. */
    public static List<Usage> byUrgency(List<Usage> usages) {
        return usages.stream().sorted(Comparator
                .comparing((Usage u) -> u.project().archived())
                .thenComparing(u -> -u.worstRatio())
                .thenComparing(u -> u.project().name(), String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private static Structure.Project match(List<Structure.Project> projects, String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        for (var project : projects) {
            if (project.name().equalsIgnoreCase(name)) {
                return project;
            }
        }
        for (var project : projects) {
            if (project.matches(name)) {
                return project;
            }
        }
        return null;
    }

    public static String money(long cents, String currency, Locale locale) {
        var format = NumberFormat.getCurrencyInstance(locale);
        try {
            var c = Currency.getInstance(currency);
            format.setCurrency(c);
            int digits = Math.max(0, Math.min(2, c.getDefaultFractionDigits()));
            format.setMinimumFractionDigits(cents % 100 == 0 ? 0 : digits);
            format.setMaximumFractionDigits(digits);
            // Amounts are always stored in hundredths, whatever the currency.
            return format.format(BigDecimal.valueOf(cents).movePointLeft(2));
        } catch (IllegalArgumentException e) {
            return BigDecimal.valueOf(cents).movePointLeft(2).toPlainString() + " " + currency;
        }
    }

    /** Parses an amount like "12 500,50" or "12,500.50" into cents. */
    public static long parseMoney(String text) {
        var value = text == null ? "" : text.strip().replace(" ", "").replace(" ", "").replace("'", "")
                .replaceAll("[^0-9,.\\-]", "");
        if (value.isEmpty()) {
            return 0;
        }
        if (value.startsWith("-")) {
            throw new IllegalArgumentException("error.project.negative");
        }
        int comma = value.lastIndexOf(',');
        int dot = value.lastIndexOf('.');
        int decimal = Math.max(comma, dot);
        String normalized;
        if (decimal >= 0 && value.length() - decimal - 1 <= 2) {
            normalized = value.substring(0, decimal).replace(",", "").replace(".", "") + "." + value.substring(decimal + 1);
        } else {
            normalized = value.replace(",", "").replace(".", "");
        }
        try {
            return new BigDecimal(normalized).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new IllegalArgumentException("error.project.amount");
        }
    }
}
