package dev.yooproject.service;

import dev.yooproject.model.Role;
import dev.yooproject.model.User;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.security.PasswordPolicy;
import dev.yooproject.storage.Repository;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

public final class AuthService {

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]{1,64}@[^\\s@]+\\.[^\\s@.]{2,}$");
    private static final int FREE_ATTEMPTS = 5;
    private static final Duration BASE_LOCK = Duration.ofSeconds(30);
    private static final Duration MAX_LOCK = Duration.ofMinutes(15);
    private static final String TEMP_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";

    private final Repository repository;
    private final PasswordHasher hasher;
    private final SecureRandom random;
    private final Clock clock;
    private String dummyHash;
    private final List<User> users;

    public AuthService(Repository repository, PasswordHasher hasher, SecureRandom random, Clock clock) throws IOException {
        this.repository = repository;
        this.hasher = hasher;
        this.random = random;
        this.clock = clock;
        this.users = new ArrayList<>(repository.loadUsers());
    }

    private synchronized String dummyHash() {
        if (dummyHash == null) {
            dummyHash = hasher.hash("timing-equalizer".toCharArray());
        }
        return dummyHash;
    }

    public synchronized List<User> users() {
        return users.stream().sorted(Comparator.comparing(User::displayName, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    public synchronized boolean hasUsers() {
        return !users.isEmpty();
    }

    public synchronized Optional<User> find(String id) {
        return users.stream().filter(u -> u.id().equals(id)).findFirst();
    }

    public static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean isValidEmail(String email) {
        var normalized = normalize(email);
        return normalized.length() <= 254 && EMAIL.matcher(normalized).matches();
    }

    public synchronized User register(String name, String email, char[] password) throws AuthException, IOException {
        var normalized = normalize(email);
        if (name == null || name.isBlank()) {
            throw new AuthException("error.name.required");
        }
        if (!isValidEmail(normalized)) {
            throw new AuthException("error.email.invalid");
        }
        if (byEmail(normalized).isPresent()) {
            throw new AuthException("error.email.taken");
        }
        var violation = PasswordPolicy.violation(password);
        if (violation != null) {
            throw new AuthException(violation, PasswordPolicy.MIN_LENGTH);
        }
        var role = users.isEmpty() ? Role.ADMIN : Role.EMPLOYEE;
        var user = new User(UUID.randomUUID().toString(), normalized, name.strip(), role, hasher.hash(password),
                true, 0, null, Instant.now(clock));
        users.add(user);
        persist();
        return user;
    }

    public User login(String email, char[] password) throws AuthException, IOException {
        var normalized = normalize(email);
        User user;
        synchronized (this) {
            user = byEmail(normalized).orElse(null);
            if (user != null && user.lockedUntil() != null && Instant.now(clock).isBefore(user.lockedUntil())) {
                long seconds = Math.max(1, Duration.between(Instant.now(clock), user.lockedUntil()).toSeconds());
                throw new AuthException("error.login.locked", seconds);
            }
        }
        boolean valid = hasher.verify(password, user == null ? dummyHash() : user.passwordHash());
        synchronized (this) {
            if (user == null) {
                throw new AuthException("error.login.invalid");
            }
            user = byEmail(normalized).orElseThrow(() -> new AuthException("error.login.invalid"));
            if (!valid) {
                int failures = user.failedLogins() + 1;
                Instant until = null;
                if (failures >= FREE_ATTEMPTS) {
                    var lock = BASE_LOCK.multipliedBy(1L << Math.min(10, failures - FREE_ATTEMPTS));
                    until = Instant.now(clock).plus(lock.compareTo(MAX_LOCK) > 0 ? MAX_LOCK : lock);
                }
                replace(user.withFailures(failures, until));
                persist();
                throw new AuthException("error.login.invalid");
            }
            if (!user.active()) {
                throw new AuthException("error.login.inactive");
            }
            var updated = hasher.needsRehash(user.passwordHash())
                    ? user.withPassword(hasher.hash(password))
                    : user.withFailures(0, null);
            if (!updated.equals(user)) {
                replace(updated);
                persist();
            }
            return updated;
        }
    }

    public synchronized void changePassword(String userId, char[] current, char[] next) throws AuthException, IOException {
        var user = find(userId).orElseThrow(() -> new AuthException("error.login.invalid"));
        if (!hasher.verify(current, user.passwordHash())) {
            throw new AuthException("error.password.current");
        }
        var violation = PasswordPolicy.violation(next);
        if (violation != null) {
            throw new AuthException(violation, PasswordPolicy.MIN_LENGTH);
        }
        replace(user.withPassword(hasher.hash(next)));
        persist();
    }

    public synchronized String resetPassword(String userId) throws IOException {
        var user = find(userId).orElseThrow();
        var temp = new StringBuilder(14);
        while (true) {
            temp.setLength(0);
            for (int i = 0; i < 12; i++) {
                temp.append(TEMP_ALPHABET.charAt(random.nextInt(TEMP_ALPHABET.length())));
            }
            if (PasswordPolicy.violation(temp.toString().toCharArray()) == null) {
                break;
            }
        }
        replace(user.withPassword(hasher.hash(temp.toString().toCharArray())));
        persist();
        return temp.toString();
    }

    public synchronized void setActive(String userId, boolean active) throws AuthException, IOException {
        var user = find(userId).orElseThrow();
        if (!active && user.isAdmin() && admins() == 1) {
            throw new AuthException("error.admin.last");
        }
        replace(user.withActive(active));
        persist();
    }

    public synchronized void setRole(String userId, Role role) throws AuthException, IOException {
        var user = find(userId).orElseThrow();
        if (role != Role.ADMIN && user.isAdmin() && admins() == 1) {
            throw new AuthException("error.admin.last");
        }
        replace(user.withRole(role));
        persist();
    }

    public synchronized void rename(String userId, String name) throws IOException {
        replace(find(userId).orElseThrow().withName(name));
        persist();
    }

    private long admins() {
        return users.stream().filter(u -> u.isAdmin() && u.active()).count();
    }

    private Optional<User> byEmail(String email) {
        return users.stream().filter(u -> u.email().equals(email)).findFirst();
    }

    private void replace(User user) {
        for (int i = 0; i < users.size(); i++) {
            if (users.get(i).id().equals(user.id())) {
                users.set(i, user);
                return;
            }
        }
    }

    private void persist() throws IOException {
        repository.saveUsers(users);
    }
}
