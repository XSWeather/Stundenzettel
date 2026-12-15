package dev.yooproject.service;

import dev.yooproject.model.DayType;
import dev.yooproject.model.LeaveDecision;
import dev.yooproject.model.User;
import dev.yooproject.model.WorkDay;
import dev.yooproject.storage.LeaveStore;
import dev.yooproject.storage.Repository;
import dev.yooproject.storage.StorageException;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Vacation requests: employees mark days as vacation, which become {@link DayType#VACATION_PENDING} (grey).
 * An administrator approves them (→ {@link DayType#VACATION}) or rejects them (→ normal working day with a
 * note). Changes go through {@link Timesheet}, so every decision is in the person's audit log.
 */
public final class LeaveService {

    /** Consecutive pending days of one person; weekends and holidays in between do not split a request. */
    public record Request(User user, LocalDate from, LocalDate to, List<LocalDate> days, String note) {

        public String id() {
            return user.id() + ":" + from;
        }
    }

    private final Repository repository;
    private final LeaveStore store;
    private final Supplier<List<User>> users;
    private final Clock clock;

    public LeaveService(Repository repository, LeaveStore store, Supplier<List<User>> users, Clock clock) {
        this.repository = repository;
        this.store = store;
        this.users = users;
        this.clock = clock;
    }

    /** All open requests, oldest first. Unreadable accounts are skipped. */
    public List<Request> pending() {
        var result = new ArrayList<Request>();
        for (var user : users.get()) {
            try {
                var sheet = sheetOf(user, "", true);
                result.addAll(group(user, sheet));
            } catch (StorageException e) {
                // reported elsewhere (team page); a broken account must not hide the others' requests
            }
        }
        result.sort(Comparator.comparing(Request::from).thenComparing(r -> r.user().displayName()));
        return result;
    }

    /** Groups pending days; a gap of free days (weekend, holiday) keeps one request together. */
    static List<Request> group(User user, Timesheet sheet) {
        var days = sheet.days().stream()
                .filter(d -> d.type() == DayType.VACATION_PENDING).map(WorkDay::date).sorted().toList();
        var result = new ArrayList<Request>();
        var current = new ArrayList<LocalDate>();
        for (var date : days) {
            if (!current.isEmpty() && !onlyFreeDaysBetween(sheet, current.getLast(), date)) {
                result.add(request(user, sheet, current));
                current = new ArrayList<>();
            }
            current.add(date);
        }
        if (!current.isEmpty()) {
            result.add(request(user, sheet, current));
        }
        return result;
    }

    private static boolean onlyFreeDaysBetween(Timesheet sheet, LocalDate a, LocalDate b) {
        for (var d = a.plusDays(1); d.isBefore(b); d = d.plusDays(1)) {
            if (sheet.isWorkingDay(d)) {
                return false;
            }
        }
        return true;
    }

    private static Request request(User user, Timesheet sheet, List<LocalDate> dates) {
        var note = dates.stream().map(d -> sheet.day(d).note()).filter(n -> !n.isBlank()).findFirst().orElse("");
        return new Request(user, dates.getFirst(), dates.getLast(), List.copyOf(dates), note);
    }

    public LeaveDecision approve(Request request, User admin, String comment) throws IOException, StorageException {
        return decide(request, admin, true, comment);
    }

    public LeaveDecision reject(Request request, User admin, String comment) throws IOException, StorageException {
        return decide(request, admin, false, comment);
    }

    private synchronized LeaveDecision decide(Request request, User admin, boolean approved, String comment)
            throws IOException, StorageException {
        if (!admin.isAdmin()) {
            throw new IllegalStateException("error.leave.notAdmin");
        }
        if (request.user().id().equals(admin.id())) {
            throw new IllegalArgumentException("error.leave.own");
        }
        var sheet = sheetOf(request.user(), admin.email(), false);
        var changed = new ArrayList<WorkDay>();
        for (var date : request.days()) {
            var day = sheet.day(date);
            if (day.type() != DayType.VACATION_PENDING) {
                continue;
            }
            if (approved) {
                changed.add(day.withType(DayType.VACATION));
            } else {
                var reason = dev.yooproject.i18n.I18n.t("leave.rejectedNote", comment.isBlank() ? "–" : comment);
                var note = day.note().isBlank() ? reason : day.note() + "\n" + reason;
                changed.add(new WorkDay(date, DayType.WORK, day.entries(), note));
            }
        }
        if (changed.isEmpty()) {
            throw new IllegalStateException("error.leave.gone");
        }
        sheet.putAll(changed);
        repository.saveAccount(request.user().id(), sheet.snapshot());
        var decision = new LeaveDecision(UUID.randomUUID().toString(), request.user().id(), request.from(), request.to(),
                changed.size(), approved, comment, admin.displayName(), Instant.now(clock), false);
        var all = new ArrayList<>(store.load());
        all.add(decision);
        if (all.size() > 2000) {
            all.subList(0, all.size() - 2000).clear();
        }
        store.save(all);
        return decision;
    }

    /** Decisions the person has not been told about yet. */
    public List<LeaveDecision> unseen(String userId) throws StorageException {
        return store.load().stream().filter(d -> d.userId().equals(userId) && !d.seen()).toList();
    }

    public void markSeen(String userId) throws IOException, StorageException {
        var all = store.load();
        if (all.stream().noneMatch(d -> d.userId().equals(userId) && !d.seen())) {
            return;
        }
        store.save(all.stream().map(d -> d.userId().equals(userId) ? d.markSeen() : d).toList());
    }

    public List<LeaveDecision> history() throws StorageException {
        var all = new ArrayList<>(store.load());
        all.sort(Comparator.comparing(LeaveDecision::decidedAt).reversed());
        return all;
    }

    private Timesheet sheetOf(User user, String actor, boolean readOnly) throws StorageException {
        return new Timesheet(repository.loadAccount(user.id()), actor.isEmpty() ? "system" : actor, readOnly, clock);
    }
}
