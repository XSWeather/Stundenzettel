package dev.yooproject.service;

import dev.yooproject.model.AuditAction;
import dev.yooproject.model.ClockState;
import dev.yooproject.model.EntrySource;
import dev.yooproject.model.OrgSettings;
import dev.yooproject.model.TimeEntry;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

public final class TimeClock {

    public enum Status { OFF, RUNNING, PAUSED }

    public interface Listener {
        default void idleDetected(Duration idle) {
        }

        default void returnedFromIdle(Duration idle) {
        }

        default void targetReached(Duration target) {
        }

        default void limitApproaching(Duration remaining) {
        }

        default void autoStopped(Duration limit) {
        }

        default void breakAdded(Duration added) {
        }

        /** Time is now being booked on this project (clock-in or project switched while running). */
        default void projectStarted(String project) {
        }
    }

    private static final Duration LIMIT_WARNING = Duration.ofMinutes(15);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final Timesheet sheet;
    private final Supplier<OrgSettings> org;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private LocalDateTime lastActivity;
    private boolean awaitingIdleDecision;
    private LocalDate notifiedDay;
    private boolean targetNotified;
    private boolean limitNotified;

    public TimeClock(Timesheet sheet, Supplier<OrgSettings> org) {
        this.sheet = sheet;
        this.org = org;
        this.lastActivity = now();
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public Status status() {
        var state = sheet.clockState().orElse(null);
        return state == null ? Status.OFF : state.isPaused() ? Status.PAUSED : Status.RUNNING;
    }

    public Optional<ClockState> state() {
        return sheet.clockState();
    }

    public boolean canClockIn() {
        return status() == Status.OFF && sheet.isEditable(sheet.today());
    }

    public void clockIn(String project, String activity) {
        if (status() != Status.OFF) {
            return;
        }
        var now = now();
        if (!sheet.isEditable(now.toLocalDate())) {
            throw new LockedException(sheet.isReadOnly() ? "error.readOnly" : "error.month.locked");
        }
        lastActivity = now;
        awaitingIdleDecision = false;
        sheet.updateClock(ClockState.startingAt(now, project, activity), AuditAction.CLOCK_IN, now.toLocalDate(), HM.format(now));
        sheet.clockState().map(ClockState::project).filter(p -> !p.isEmpty())
                .ifPresent(p -> listeners.forEach(l -> l.projectStarted(p)));
    }

    public void pause() {
        sheet.clockState().filter(s -> !s.isPaused()).ifPresent(s -> {
            var now = now();
            sheet.updateClock(s.pause(now, false), AuditAction.CLOCK_PAUSE, now.toLocalDate(), HM.format(now));
        });
    }

    public void resume() {
        sheet.clockState().filter(ClockState::isPaused).ifPresent(s -> {
            var now = now();
            awaitingIdleDecision = false;
            lastActivity = now;
            sheet.updateClock(s.resume(now, true), AuditAction.CLOCK_RESUME, now.toLocalDate(), HM.format(now));
        });
    }

    public void describe(String project, String activity) {
        sheet.clockState().ifPresent(s -> {
            var next = s.describe(project, activity);
            if (!s.project().equals(next.project()) || !s.activity().equals(next.activity())) {
                sheet.updateClock(next, null, null, null);
                if (!next.project().isEmpty() && !next.project().equalsIgnoreCase(s.project())) {
                    listeners.forEach(l -> l.projectStarted(next.project()));
                }
            }
        });
    }

    public Optional<TimeEntry> clockOut() {
        return stop(now(), AuditAction.CLOCK_OUT);
    }

    public Optional<TimeEntry> recoverStale() {
        var state = sheet.clockState().orElse(null);
        if (state == null || !state.start().toLocalDate().isBefore(sheet.today())) {
            return Optional.empty();
        }
        var limit = org.get().dailyLimit();
        var latest = state.start().plus(limit).plus(state.pauseAt(state.start().plus(limit)));
        var endOfDay = state.start().toLocalDate().atTime(LocalTime.of(23, 59));
        var end = latest.isBefore(endOfDay) ? latest : endOfDay;
        if (state.isPaused() && state.pausedSince().isBefore(end)) {
            end = state.pausedSince();
            sheet.updateClock(state.resume(end, false), null, null, null);
        }
        return stop(end, AuditAction.AUTO_STOP);
    }

    private Optional<TimeEntry> stop(LocalDateTime end, AuditAction action) {
        var state = sheet.clockState().orElse(null);
        if (state == null) {
            return Optional.empty();
        }
        var closed = state.isPaused() ? state.resume(end, true) : state;
        var date = closed.start().toLocalDate();
        var start = closed.start().truncatedTo(ChronoUnit.MINUTES);
        var finish = end.truncatedTo(ChronoUnit.MINUTES);
        var span = Duration.between(start, finish);
        var pause = closed.paused().truncatedTo(ChronoUnit.MINUTES);

        sheet.updateClock(null, action, date, HM.format(start) + "–" + HM.format(finish));
        awaitingIdleDecision = false;
        if (span.toMinutes() < 1 || span.compareTo(Duration.ofHours(24)) >= 0 || pause.compareTo(span) >= 0
                || !sheet.isEditable(date)) {
            return Optional.empty();
        }

        var entry = new TimeEntry(start.toLocalTime(), finish.toLocalTime(), pause, closed.project(), closed.activity(),
                EntrySource.CLOCK);
        var day = sheet.day(date).plus(entry);
        if (org.get().autoBreak()) {
            long deficit = WorkTimeRules.requiredBreakMinutes(day.worked()) - WorkTimeRules.breakMinutes(day);
            if (deficit > 0 && entry.net().toMinutes() > deficit) {
                var adjusted = entry.withPause(entry.pause().plusMinutes(deficit));
                day = sheet.day(date).plus(adjusted);
                entry = adjusted;
                sheet.log(AuditAction.AUTO_BREAK, date, deficit + "m");
                var added = Duration.ofMinutes(deficit);
                listeners.forEach(l -> l.breakAdded(added));
            }
        }
        var room = org.get().dailyLimit().minus(sheet.day(date).worked());
        room = Duration.ofMinutes(room.toMinutes());
        if (room.compareTo(Duration.ZERO) <= 0) {
            return Optional.empty();
        }
        if (entry.net().compareTo(room) > 0) {
            entry = new TimeEntry(entry.start(), entry.start().plus(entry.pause()).plus(room), entry.pause(),
                    entry.project(), entry.activity(), entry.source());
            day = sheet.day(date).plus(entry);
        }
        sheet.put(day);
        return Optional.of(entry);
    }

    public Duration netToday() {
        var now = now();
        var today = now.toLocalDate();
        var net = sheet.day(today).worked();
        var state = sheet.clockState().orElse(null);
        if (state != null) {
            var from = state.start().toLocalDate().equals(today) ? state : null;
            if (from != null) {
                net = net.plus(from.netAt(now));
            }
        }
        return net;
    }

    public Duration runningNet() {
        return sheet.clockState().map(s -> s.netAt(now())).orElse(Duration.ZERO);
    }

    public Duration runningPause() {
        return sheet.clockState().map(s -> s.pauseAt(now())).orElse(Duration.ZERO);
    }

    public void markActivity() {
        var now = now();
        lastActivity = now;
        var state = sheet.clockState().orElse(null);
        if (state != null && state.autoPaused() && state.isPaused() && !awaitingIdleDecision) {
            awaitingIdleDecision = true;
            var idle = Duration.between(state.pausedSince(), now);
            listeners.forEach(l -> l.returnedFromIdle(idle));
        }
    }

    public void resolveIdle(boolean countAsPause) {
        sheet.clockState().filter(ClockState::isPaused).ifPresent(s -> {
            var now = now();
            awaitingIdleDecision = false;
            lastActivity = now;
            sheet.updateClock(s.resume(now, countAsPause), countAsPause ? AuditAction.AUTO_PAUSE : AuditAction.CLOCK_RESUME,
                    now.toLocalDate(), Duration.between(s.pausedSince(), now).toMinutes() + "m");
        });
    }

    public void tick() {
        var state = sheet.clockState().orElse(null);
        if (state == null) {
            return;
        }
        var now = now();
        var settings = org.get();

        if (!state.isPaused() && settings.idleMinutes() > 0) {
            var idle = Duration.between(lastActivity, now);
            if (idle.toMinutes() >= settings.idleMinutes()) {
                sheet.updateClock(state.pause(lastActivity, true), null, null, null);
                listeners.forEach(l -> l.idleDetected(idle));
                return;
            }
        }

        var today = now.toLocalDate();
        if (!today.equals(notifiedDay)) {
            notifiedDay = today;
            targetNotified = false;
            limitNotified = false;
        }
        if (state.isPaused()) {
            return;
        }
        var net = netToday();
        var target = sheet.contract().dailyTarget();
        var limit = settings.dailyLimit();
        boolean warnings = sheet.preferences().overtimeWarnings();

        if (warnings && !targetNotified && sheet.isWorkingDay(today) && net.compareTo(target) >= 0) {
            targetNotified = true;
            listeners.forEach(l -> l.targetReached(target));
        }
        if (!limitNotified && net.compareTo(limit.minus(LIMIT_WARNING)) >= 0 && net.compareTo(limit) < 0) {
            limitNotified = true;
            var remaining = limit.minus(net);
            listeners.forEach(l -> l.limitApproaching(remaining));
        }
        if (settings.autoStop() && net.compareTo(limit) >= 0) {
            stop(now, AuditAction.AUTO_STOP);
            listeners.forEach(l -> l.autoStopped(limit));
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(sheet.clock());
    }
}
