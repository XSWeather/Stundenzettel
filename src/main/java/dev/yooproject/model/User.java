package dev.yooproject.model;

import java.time.Instant;
import java.util.Objects;

public record User(String id, String email, String name, Role role, String passwordHash,
                   boolean active, int failedLogins, Instant lockedUntil, Instant createdAt) {

    public User {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(passwordHash, "passwordHash");
        Objects.requireNonNull(createdAt, "createdAt");
        name = name == null ? "" : name.strip();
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
            if (!part.isEmpty() && out.length() < 2) {
                out.appendCodePoint(Character.toUpperCase(part.codePointAt(0)));
            }
        }
        return out.isEmpty() ? "?" : out.toString();
    }

    public User withPassword(String hash) {
        return new User(id, email, name, role, hash, active, 0, null, createdAt);
    }

    public User withFailures(int failures, Instant until) {
        return new User(id, email, name, role, passwordHash, active, failures, until, createdAt);
    }

    public User withActive(boolean value) {
        return new User(id, email, name, role, passwordHash, value, failedLogins, lockedUntil, createdAt);
    }

    public User withRole(Role value) {
        return new User(id, email, name, value, passwordHash, active, failedLogins, lockedUntil, createdAt);
    }

    public User withName(String value) {
        return new User(id, email, value, role, passwordHash, active, failedLogins, lockedUntil, createdAt);
    }
}
