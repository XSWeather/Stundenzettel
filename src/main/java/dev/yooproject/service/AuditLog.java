package dev.yooproject.service;

import dev.yooproject.model.AuditAction;
import dev.yooproject.model.AuditEvent;
import dev.yooproject.security.Crypto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class AuditLog {

    private static final String GENESIS = "0".repeat(64);

    private final List<AuditEvent> events;

    public AuditLog(List<AuditEvent> events) {
        this.events = new ArrayList<>(events);
    }

    public List<AuditEvent> events() {
        return Collections.unmodifiableList(events);
    }

    public String head() {
        return events.isEmpty() ? GENESIS : events.getLast().hash();
    }

    public AuditEvent append(Instant at, String actor, AuditAction action, LocalDate date, String detail) {
        var hash = hash(head(), at, actor, action, date, detail);
        var event = new AuditEvent(at, actor, action, date, detail == null ? "" : detail, hash);
        events.add(event);
        return event;
    }

    public int firstBroken() {
        var previous = GENESIS;
        for (int i = 0; i < events.size(); i++) {
            var e = events.get(i);
            if (!hash(previous, e.at(), e.actor(), e.action(), e.date(), e.detail()).equals(e.hash())) {
                return i;
            }
            previous = e.hash();
        }
        return -1;
    }

    public boolean isIntact() {
        return firstBroken() < 0;
    }

    private static String hash(String previous, Instant at, String actor, AuditAction action, LocalDate date, String detail) {
        return Crypto.sha256(previous + '|' + at.toEpochMilli() + '|' + actor + '|' + action.name() + '|'
                + (date == null ? "" : date.toString()) + '|' + (detail == null ? "" : detail));
    }
}
