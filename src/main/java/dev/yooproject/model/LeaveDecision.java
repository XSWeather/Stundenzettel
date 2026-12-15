package dev.yooproject.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/** An administrator's answer to a vacation request, kept for the history and to inform the employee once. */
public record LeaveDecision(String id, String userId, LocalDate from, LocalDate to, int days, boolean approved,
                            String comment, String decidedBy, Instant decidedAt, boolean seen) {

    public LeaveDecision {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(decidedAt, "decidedAt");
        comment = Text.plain(comment, 300);
        decidedBy = Text.plain(decidedBy, 120);
    }

    public LeaveDecision markSeen() {
        return new LeaveDecision(id, userId, from, to, days, approved, comment, decidedBy, decidedAt, true);
    }
}
