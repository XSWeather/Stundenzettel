package dev.yooproject.service;

import dev.yooproject.model.Role;
import dev.yooproject.model.SecuritySettings;
import dev.yooproject.model.Text;
import dev.yooproject.model.User;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.security.PasswordPolicy;
import dev.yooproject.security.Turnstile;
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

    private static final Pattern EMAIL = Pattern.compile(
            "^[a-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*\\.[a-z]{2,63}$");
    private static final int FREE_ATTEMPTS = 5;
    private static final Duration BASE_LOCK = Duration.ofSeconds(30);
    private static final Duration MAX_LOCK = Duration.ofMinutes(15);
    private static final String TEMP_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";

    /** Told about changes that must end existing sessions. */
    public interface Listener {
        void passwordChanged(String userId, boolean bySelf);

        void deactivated(String userId);
    }

    private final Repository repository;
    private final PasswordHasher hasher;
    private final SecureRandom random;
    private final Clock clock;
    private String dummyHash;
    private final List<User> users;
    private volatile Listener listener;

    public AuthService(Repository repository, PasswordHasher hasher, SecureRandom random, Clock clock) throws IOException {
        this.repository = repository;
        this.hasher = hasher;
        this.random = random;
        this.clock = clock;
        this.users = new ArrayList<>(repository.loadUsers());
    }

    public void listener(Listener value) {
        this.listener = value;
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

    /**
     * Creates an account from the sign-in screen. The very first account becomes administrator and needs no
     * check; every further one needs self-registration to be allowed and, if configured, a fresh Turnstile pass.
     */
    public User register(String name, String email, char[] password, SecuritySettings rules, Turnstile.Pass pass)
            throws AuthException, IOException {
        synchronized (this) {
            if (!users.isEmpty()) {
                if (!rules.selfRegistration()) {
                    throw new AuthException("error.register.disabled");
                }
                if (rules.captchaActive() && (pass == null || !pass.consume(Instant.now(clock)))) {
                    throw new AuthException("error.captcha.required");
                }
            }
            return create(name, email, password, users.isEmpty() ? Role.ADMIN : Role.EMPLOYEE, false);
        }
    }

    /** An administrator creates an account; returns the one-time password the person must change at first sign-in. */
    public synchronized String createUser(String name, String email, Role role) throws AuthException, IOException {
        var temp = temporaryPassword();
        create(name, email, temp.toCharArray(), role, true);
        return temp;
    }

    private User create(String name, String email, char[] password, Role role, boolean mustChange)
            throws AuthException, IOException {
        var normalized = normalize(email);
        var cleanName = Text.plain(name, User.MAX_NAME);
        if (cleanName.isEmpty()) {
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
        var now = Instant.now(clock);
        var user = new User(UUID.randomUUID().toString(), normalized, cleanName, role, hasher.hash(password),
                true, 0, null, now, mustChange, mustChange ? null : now);
        users.add(user);
        persist();
        return user;
    }

    public User login(String email, char[] password) throws AuthException, IOException {
        var normalized = normalize(email);
        if (password.length > PasswordPolicy.MAX_LENGTH || normalized.length() > 254) {
            throw new AuthException("error.login.invalid");
        }
        User user;
        synchronized (this) {
            user = byEmail(normalized).orElse(null);
            if (user != null && user.lockedUntil() != null && Instant.now(clock).isBefore(user.lockedUntil())) {
                long seconds = Math.max(1, Duration.between(Instant.now(clock), user.lockedUntil()).toSeconds());
                throw new AuthException("error.login.locked", seconds).forUser(user.id());
            }
        }
        boolean valid = hasher.verify(password, user == null ? dummyHash() : user.passwordHash());
        synchronized (this) {
            if (user == null) {
                throw new AuthException("error.login.unknown");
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
                throw new AuthException("error.login.invalid").forUser(user.id());
            }
            if (!user.active()) {
                throw new AuthException("error.login.inactive").forUser(user.id());
            }
            var updated = (hasher.needsRehash(user.passwordHash())
                    ? user.withPassword(hasher.hash(password), user.mustChangePassword())
                    : user).withLastLogin(Instant.now(clock));
            if (!updated.equals(user)) {
                replace(updated);
                persist();
            }
            return updated;
        }
    }

    public void changePassword(String userId, char[] current, char[] next) throws AuthException, IOException {
        synchronized (this) {
            var user = find(userId).orElseThrow(() -> new AuthException("error.login.invalid"));
            if (current.length > PasswordPolicy.MAX_LENGTH || !hasher.verify(current, user.passwordHash())) {
                throw new AuthException("error.password.current");
            }
            if (java.util.Arrays.equals(current, next)) {
                throw new AuthException("error.password.same");
            }
            setPassword(user, next, false);
        }
        notifyPasswordChanged(userId, true);
    }

    /** First sign-in with a one-time password: the new password replaces it without asking for the old one. */
    public void completeForcedChange(String userId, char[] next) throws AuthException, IOException {
        synchronized (this) {
            var user = find(userId).orElseThrow(() -> new AuthException("error.login.invalid"));
            if (!user.mustChangePassword()) {
                throw new AuthException("error.password.current");
            }
            if (hasher.verify(next, user.passwordHash())) {
                throw new AuthException("error.password.same");
            }
            setPassword(user, next, false);
        }
        notifyPasswordChanged(userId, true);
    }

    private void setPassword(User user, char[] next, boolean mustChange) throws AuthException, IOException {
        var violation = PasswordPolicy.violation(next);
        if (violation != null) {
            throw new AuthException(violation, PasswordPolicy.MIN_LENGTH);
        }
        replace(user.withPassword(hasher.hash(next), mustChange));
        persist();
    }

    public String resetPassword(String userId) throws IOException {
        String temp;
        synchronized (this) {
            var user = find(userId).orElseThrow();
            temp = temporaryPassword();
            replace(user.withPassword(hasher.hash(temp.toCharArray()), true));
            persist();
        }
        notifyPasswordChanged(userId, false);
        return temp;
    }

    /** Stores the time of a sign-in that did not need the password (remembered session). */
    public synchronized User recordLogin(String userId) throws IOException {
        var user = find(userId).orElseThrow();
        var updated = user.withLastLogin(Instant.now(clock));
        replace(updated);
        persist();
        return updated;
    }

    private String temporaryPassword() {
        var temp = new StringBuilder(14);
        while (true) {
            temp.setLength(0);
            for (int i = 0; i < 14; i++) {
                temp.append(TEMP_ALPHABET.charAt(random.nextInt(TEMP_ALPHABET.length())));
            }
            if (PasswordPolicy.violation(temp.toString().toCharArray()) == null) {
                return temp.toString();
            }
        }
    }

    private void notifyPasswordChanged(String userId, boolean bySelf) {
        var current = listener;
        if (current != null) {
            current.passwordChanged(userId, bySelf);
        }
    }

    public void setActive(String userId, boolean active) throws AuthException, IOException {
        synchronized (this) {
            var user = find(userId).orElseThrow();
            if (!active && user.isAdmin() && admins() == 1) {
                throw new AuthException("error.admin.last");
            }
            replace(user.withActive(active).withFailures(0, null));
            persist();
        }
        var current = listener;
        if (!active && current != null) {
            current.deactivated(userId);
        }
    }

    public synchronized void setRole(String userId, Role role) throws AuthException, IOException {
        var user = find(userId).orElseThrow();
        if (role != Role.ADMIN && user.isAdmin() && admins() == 1) {
            throw new AuthException("error.admin.last");
        }
        replace(user.withRole(role));
        persist();
    }

    public synchronized void rename(String userId, String name) throws AuthException, IOException {
        if (Text.plain(name, User.MAX_NAME).isEmpty()) {
            throw new AuthException("error.name.required");
        }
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
