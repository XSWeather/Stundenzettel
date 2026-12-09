package dev.yooproject.model;

import java.time.Instant;
import java.time.LocalDate;

public record AuditEvent(Instant at, String actor, AuditAction action, LocalDate date, String detail, String hash) {
}
