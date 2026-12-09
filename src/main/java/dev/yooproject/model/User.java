package dev.yooproject.model;

import java.time.Instant;
import java.util.Objects;

public record User(String id, String email, String name, Role role, String passwordHash,
                   boolean active, int failedLogins, Instant lockedUntil, Instant createdAt,
                   boolean mustChangePassword, Instant lastLogin) {

    public static final int MAX_NAME = 80;

    public User {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(passwordHash, "passwordHash");
        Objects.requireNonNull(createdAt, "createdAt");
        name = Text.plain(name, MAX_NAME);
        failedLogins = Math.max(0, failedLogins);
    }

    public User(String id, String email, String name, Role role, String passwordHash,
                boolean active, int failedLogins, Instant lockedUntil, Instant createdAt) {
        this(id, email, name, role, passwordHash, active, failedLogins, lockedUntil, createdAt, false, null);
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public String displayName() {
        return name.isEmpty() ? email : name;
    }

    public String initials() {
        var parts = displayName().trim().split("[\\s@._-]+");
        var out = new StringBuilder(2);
        for (var part : parts) {
            if (!part.isEmpty() && out.length() < 2 && Character.isLetterOrDigit(part.codePointAt(0))) {
                out.appendCodePoint(Character.toUpperCase(part.codePointAt(0)));
            }
        }
        return out.isEmpty() ? "?" : out.toString();
    }

    public User withPassword(String hash) {
        return withPassword(hash, false);
    }

    public User withPassword(String hash, boolean mustChange) {
        return new User(id, email, name, role, hash, active, 0, null, createdAt, mustChange, lastLogin);
    }

    public User withFailures(int failures, Instant until) {
        return new User(id, email, name, role, passwordHash, active, failures, until, createdAt, mustChangePassword, lastLogin);
    }

    public User withActive(boolean value) {
        return new User(id, email, name, role, passwordHash, value, failedLogins, lockedUntil, createdAt, mustChangePassword, lastLogin);
    }

    public User withRole(Role value) {
        return new User(id, email, name, value, passwordHash, active, failedLogins, lockedUntil, createdAt, mustChangePassword, lastLogin);
    }

    public User withName(String value) {
        return new User(id, email, value, role, passwordHash, active, failedLogins, lockedUntil, createdAt, mustChangePassword, lastLogin);
    }

    public User withLastLogin(Instant value) {
        return new User(id, email, name, role, passwordHash, active, 0, null, createdAt, mustChangePassword, value);
    }
}
