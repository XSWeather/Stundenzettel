package dev.yooproject.service;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.AuditAction;
import dev.yooproject.model.AuditEvent;
import dev.yooproject.model.ClockState;
import dev.yooproject.model.Contract;
import dev.yooproject.model.DayType;
import dev.yooproject.model.MonthStatus;
import dev.yooproject.model.Preferences;
import dev.yooproject.model.Summary;
import dev.yooproject.model.TimeEntry;
import dev.yooproject.model.WorkDay;
import dev.yooproject.storage.AccountData;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

public final class Timesheet {

    private static final int HISTORY_LIMIT = 200;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final String actor;
    private final boolean readOnly;
    private final Clock clock;
    private final NavigableMap<LocalDate, WorkDay> days = new TreeMap<>();
    private final Map<YearMonth, MonthStatus> months = new HashMap<>();
    private final AuditLog audit;
    private final Deque<List<Edit>> undo = new ArrayDeque<>();
    private final Deque<List<Edit>> redo = new ArrayDeque<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private Contract contract;
    private Preferences preferences;
    private ClockState clockState;
    private HolidayCalendar holidays;
    private Supplier<Duration> dailyLimit;
    private Supplier<List<String>> projectChoices;

    public Timesheet(AccountData data, String actor, boolean readOnly, Clock clock) {
        this.actor = Objects.requireNonNull(actor);
        this.readOnly = readOnly;
        this.clock = clock;
        this.contract = data.contract();
        this.preferences = data.preferences();
        this.clockState = data.clock();
        this.holidays = new HolidayCalendar(contract.state());
        this.audit = new AuditLog(data.audit());
        this.months.putAll(data.months());
        for (var day : data.days()) {
            if (!day.isBlank()) {
                days.put(day.date(), day);
            }
        }
    }

    public AccountData snapshot() {
        return new AccountData(contract, preferences, List.copyOf(days.values()), months, audit.events(), clockState);
    }

    public void addListener(Runnable listener) {
        listeners.add(listener);
    }

    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    public Clock clock() {
        return clock;
    }

    private boolean vacationNeedsApproval;

    /** Employees: choosing "vacation" files a request (grey, pending) that an administrator approves. */
    public void vacationNeedsApproval(boolean value) {
        vacationNeedsApproval = value;
    }

    public boolean vacationNeedsApproval() {
        return vacationNeedsApproval;
    }

    public void dailyLimit(Supplier<Duration> limit) {
        this.dailyLimit = limit;
    }

    public void projectChoices(Supplier<List<String>> choices) {
        this.projectChoices = choices;
    }

    public void validate(WorkDay day) {
        if (!isEditable(day.date())) {
            throw new LockedException(readOnly ? "error.readOnly" : "error.month.locked");
        }
        var before = days.get(day.date());
        var limit = dailyLimit == null ? Duration.ofHours(24) : dailyLimit.get();
        var known = new java.util.HashSet<WorkTimeRules.Kind>();
        if (before != null) {
            WorkTimeRules.check(before, limit).forEach(issue -> known.add(issue.kind()));
        }
        for (var issue : WorkTimeRules.check(day, limit)) {
            switch (issue.kind()) {
                case OVERLAP -> {
                    if (!known.contains(issue.kind())) {
                        throw new IllegalArgumentException(I18n.t("rule.overlap"));
                    }
                }
                case SHORT_BREAK -> {
                    if (!known.contains(issue.kind())) {
                        throw new IllegalArgumentException(I18n.t("rule.shortBreak", issue.threshold(), issue.value()));
                    }
                }
                case OVER_LIMIT -> {
                    if (exceedsLimit(before, day)) {
                        throw new IllegalArgumentException(I18n.t("rule.overLimit", issue.value()));
                    }
                }
            }
        }
    }

    public boolean exceedsLimit(WorkDay before, WorkDay after) {
        if (dailyLimit == null || after == null || after.entries().isEmpty()) {
            return false;
        }
        var previous = before == null ? Duration.ZERO : before.worked();
        var worked = after.worked();
        return worked.compareTo(dailyLimit.get()) > 0 && worked.compareTo(previous) > 0;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public boolean isReadOnly() {
        return readOnly;
    }

    public Contract contract() {
        return contract;
    }

    public Preferences preferences() {
        return preferences;
    }

    public HolidayCalendar holidays() {
        return holidays;
    }

    public AuditLog audit() {
        return audit;
    }

    public List<AuditEvent> auditEvents() {
        return audit.events();
    }

    public Optional<ClockState> clockState() {
        return Optional.ofNullable(clockState);
    }

    public MonthStatus status(YearMonth month) {
        return months.getOrDefault(month, MonthStatus.OPEN);
    }

    public boolean isEditable(LocalDate date) {
        return !readOnly && !status(YearMonth.from(date)).isLocked();
    }

    public WorkDay day(LocalDate date) {
        var day = days.get(date);
        return day != null ? day : WorkDay.empty(date);
    }

    public Collection<WorkDay> days() {
        return Collections.unmodifiableCollection(days.values());
    }

    public Collection<WorkDay> between(LocalDate from, LocalDate to) {
        return to.isBefore(from) ? List.of() : Collections.unmodifiableCollection(days.subMap(from, true, to, true).values());
    }

    public Optional<LocalDate> firstDate() {
        return days.isEmpty() ? Optional.empty() : Optional.of(days.firstKey());
    }

    public void put(WorkDay day) {
        putAll(List.of(day));
    }

    public void putAll(Collection<WorkDay> requested) {
        var changed = new ArrayList<WorkDay>(requested.size());
        for (var day : requested) {
            var before = days.get(day.date());
            boolean newVacation = day.type() == DayType.VACATION && (before == null || before.type() != DayType.VACATION);
            changed.add(vacationNeedsApproval && newVacation ? day.withType(DayType.VACATION_PENDING) : day);
            if (vacationNeedsApproval && day.type() == DayType.VACATION_PENDING
                    && (before == null || before.type() != DayType.VACATION_PENDING) && !newVacation) {
                throw new IllegalArgumentException("error.leave.onlyRequest");
            }
        }
        for (var day : changed) {
            if (!isEditable(day.date())) {
                throw new LockedException(readOnly ? "error.readOnly" : "error.month.locked");
            }
            if (exceedsLimit(days.get(day.date()), day)) {
                throw new IllegalArgumentException("error.entry.overLimit");
            }
        }
        var edits = new ArrayList<Edit>(changed.size());
        for (var day : changed) {
            var before = days.get(day.date());
            var after = day.isBlank() ? null : day;
            if (!Objects.equals(before, after)) {
                write(day.date(), after);
                edits.add(new Edit(day.date(), before, after));
            }
        }
        if (edits.isEmpty()) {
            return;
        }
        edits.forEach(this::record);
        undo.push(edits);
        if (undo.size() > HISTORY_LIMIT) {
            undo.removeLast();
        }
        redo.clear();
        fire();
    }

    public boolean canUndo() {
        return !undo.isEmpty() && undo.peek().stream().allMatch(e -> isEditable(e.date()) && !exceedsLimit(days.get(e.date()), e.before()));
    }

    public boolean canRedo() {
        return !redo.isEmpty() && redo.peek().stream().allMatch(e -> isEditable(e.date()) && !exceedsLimit(days.get(e.date()), e.after()));
    }

    public Optional<LocalDate> undo() {
        if (!canUndo()) {
            return Optional.empty();
        }
        var edits = undo.pop();
        for (int i = edits.size() - 1; i >= 0; i--) {
            var edit = edits.get(i);
            write(edit.date(), edit.before());
            record(new Edit(edit.date(), edit.after(), edit.before()));
        }
        redo.push(edits);
        fire();
        return Optional.of(edits.getFirst().date());
    }

    public Optional<LocalDate> redo() {
        if (!canRedo()) {
            return Optional.empty();
        }
        var edits = redo.pop();
        for (var edit : edits) {
            write(edit.date(), edit.after());
            record(edit);
        }
        undo.push(edits);
        fire();
        return Optional.of(edits.getFirst().date());
    }

    public void submit(YearMonth month) {
        if (readOnly) {
            throw new LockedException("error.readOnly");
        }
        if (month.isAfter(YearMonth.from(today()))) {
            throw new IllegalArgumentException("error.month.future");
        }
        changeStatus(month, MonthStatus.SUBMITTED, AuditAction.SUBMITTED);
    }

    public void approve(YearMonth month) {
        changeStatus(month, MonthStatus.APPROVED, AuditAction.APPROVED);
    }

    public void reopen(YearMonth month) {
        changeStatus(month, MonthStatus.OPEN, AuditAction.REOPENED);
    }

    private void changeStatus(YearMonth month, MonthStatus status, AuditAction action) {
        if (status(month) == status) {
            return;
        }
        if (status == MonthStatus.OPEN) {
            months.remove(month);
        } else {
            months.put(month, status);
        }
        undo.clear();
        redo.clear();
        log(action, month.atDay(1), month.toString());
        fire();
    }

    public void updateContract(Contract next) {
        if (next.equals(contract)) {
            return;
        }
        if (next.state() != contract.state()) {
            holidays = new HolidayCalendar(next.state());
        }
        log(AuditAction.CONTRACT_CHANGED, null, contract.weeklyTarget().toMinutes() + "m→" + next.weeklyTarget().toMinutes()
                + "m " + contract.state().name() + "→" + next.state().name());
        contract = next;
        fire();
    }

    public void updatePreferences(Preferences next) {
        if (!next.equals(preferences)) {
            preferences = next;
            fire();
        }
    }

    void updateClock(ClockState next, AuditAction action, LocalDate date, String detail) {
        clockState = next;
        if (action != null) {
            log(action, date, detail);
        }
        fire();
    }

    public void log(AuditAction action, LocalDate date, String detail) {
        audit.append(Instant.now(clock), actor, action, date, detail);
    }

    public boolean isWorkingDay(LocalDate date) {
        return contract.workDays().contains(date.getDayOfWeek()) && !holidays.isHoliday(date);
    }

    public Duration target(LocalDate date) {
        if (!isWorkingDay(date)) {
            return Duration.ZERO;
        }
        var day = days.get(date);
        return day != null && day.type().isExempt() ? Duration.ZERO : contract.dailyTarget();
    }

    public Summary summarize(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            return Summary.EMPTY;
        }
        long daily = contract.dailyTarget().toSeconds();
        long target = 0;
        for (var date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (isWorkingDay(date)) {
                target += daily;
            }
        }
        long worked = 0;
        int vacation = 0;
        int sick = 0;
        for (var day : days.subMap(from, true, to, true).values()) {
            worked += day.worked().toSeconds();
            if (!isWorkingDay(day.date())) {
                continue;
            }
            if (day.type().isExempt()) {
                target -= daily;
            }
            if (day.type() == DayType.VACATION) {
                vacation++;
            } else if (day.type() == DayType.SICK) {
                sick++;
            }
        }
        return new Summary(Duration.ofSeconds(target), Duration.ofSeconds(worked), vacation, sick);
    }

    public Duration accountBalance(LocalDate until) {
        var first = firstDate().orElse(null);
        return first == null || first.isAfter(until) ? Duration.ZERO : summarize(first, until).balance();
    }

    public List<String> projects() {
        if (projectChoices != null) {
            return projectChoices.get();
        }
        var counts = new HashMap<String, Integer>();
        for (var day : days.values()) {
            for (TimeEntry entry : day.entries()) {
                if (!entry.project().isEmpty()) {
                    counts.merge(entry.project(), 1, Integer::sum);
                }
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(30)
                .map(Map.Entry::getKey)
                .toList();
    }

    private void record(Edit edit) {
        var date = edit.date();
        var before = edit.before() == null ? WorkDay.empty(date) : edit.before();
        var after = edit.after() == null ? WorkDay.empty(date) : edit.after();
        if (before.type() != after.type()) {
            log(AuditAction.TYPE_CHANGED, date, before.type() + "→" + after.type());
        }
        if (!before.note().equals(after.note())) {
            log(AuditAction.NOTE_CHANGED, date, after.note().length() > 80 ? after.note().substring(0, 80) + "…" : after.note());
        }
        var removed = new ArrayList<>(before.entries());
        after.entries().forEach(removed::remove);
        var added = new ArrayList<>(after.entries());
        before.entries().forEach(added::remove);
        if (removed.size() == 1 && added.size() == 1) {
            log(AuditAction.ENTRY_CHANGED, date, describe(removed.getFirst()) + " → " + describe(added.getFirst()));
            return;
        }
        removed.forEach(e -> log(AuditAction.ENTRY_REMOVED, date, describe(e)));
        added.forEach(e -> log(AuditAction.ENTRY_ADDED, date, describe(e)));
    }

    private static String describe(TimeEntry e) {
        return HM.format(e.start()) + "–" + HM.format(e.end()) + " −" + e.pause().toMinutes() + "m " + e.source()
                + (e.project().isEmpty() ? "" : " " + e.project());
    }

    private void write(LocalDate date, WorkDay day) {
        if (day == null) {
            days.remove(date);
        } else {
            days.put(date, day);
        }
    }

    private void fire() {
        for (var listener : listeners) {
            listener.run();
        }
    }

    private record Edit(LocalDate date, WorkDay before, WorkDay after) {
    }
}
