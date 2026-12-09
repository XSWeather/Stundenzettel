package dev.yooproject.model;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * One sign-in, successful or not, as it appears in the session history.
 *
 * @param tokenHash SHA-256 of the "stay signed in" token; empty for sessions that end when the app closes
 * @param expires   when a remembered session stops working; {@code null} for sessions that are not remembered
 * @param ended     when the session was closed; {@code null} while it is still usable
 */
public record SessionRecord(String id, String userId, String email, Method method, Instant started, Instant lastSeen,
                            Instant expires, Instant ended, EndReason reason, String tokenHash, String deviceId,
                            String host, String os, String localIps, String publicIp) {

    public enum Method {
        /** Signed in with e-mail and password. */
        PASSWORD,
        /** Restored on start-up from a remembered sign-in. */
        REMEMBERED,
        /** Account was just created. */
        REGISTERED,
        /** Sign-in attempt that failed. */
        FAILED
    }

    public enum EndReason {
        NONE, LOGOUT, APP_CLOSED, EXPIRED, REVOKED, IP_CHANGED, PASSWORD_CHANGED, DEACTIVATED, WRONG_PASSWORD,
        UNKNOWN_ACCOUNT, LOCKED, INACTIVE
    }

    public enum Status { ACTIVE, SUSPENDED, ENDED, FAILED }

    public SessionRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(started, "started");
        userId = userId == null ? "" : userId;
        email = Text.plain(email, 254);
        lastSeen = lastSeen == null ? started : lastSeen;
        reason = reason == null ? EndReason.NONE : reason;
        tokenHash = tokenHash == null ? "" : tokenHash;
        deviceId = deviceId == null ? "" : deviceId;
        host = Text.plain(host, 120);
        os = Text.plain(os, 120);
        localIps = Text.plain(localIps, 400);
        publicIp = Text.plain(publicIp, 64);
    }

    public boolean remembered() {
        return !tokenHash.isEmpty();
    }

    public boolean isOpen(Instant now) {
        return method != Method.FAILED && ended == null && (expires == null || now.isBefore(expires));
    }

    /**
     * ACTIVE: in use right now (this app run). SUSPENDED: remembered, app closed, will resume on next start.
     */
    public Status status(Instant now, String currentSessionId) {
        if (method == Method.FAILED) {
            return Status.FAILED;
        }
        if (!isOpen(now)) {
            return Status.ENDED;
        }
        return id.equals(currentSessionId) ? Status.ACTIVE : Status.SUSPENDED;
    }

    public Duration length(Instant now) {
        var end = ended != null ? ended : lastSeen;
        if (end == null || end.isBefore(started)) {
            return Duration.ZERO;
        }
        return Duration.between(started, end);
    }

    public SessionRecord seen(Instant now, String newLocalIps, String newPublicIp, Instant newExpires) {
        return new SessionRecord(id, userId, email, method, started, now, newExpires, ended, reason, tokenHash, deviceId,
                host, os, newLocalIps == null ? localIps : newLocalIps,
                newPublicIp == null || newPublicIp.isEmpty() ? publicIp : newPublicIp);
    }

    public SessionRecord end(Instant now, EndReason why) {
        if (ended != null) {
            return this;
        }
        return new SessionRecord(id, userId, email, method, started, now.isBefore(lastSeen) ? lastSeen : now, expires,
                now, why, tokenHash, deviceId, host, os, localIps, publicIp);
    }

    public SessionRecord forget() {
        return new SessionRecord(id, userId, email, method, started, lastSeen, expires, ended, reason, "", deviceId,
                host, os, localIps, publicIp);
    }
}
