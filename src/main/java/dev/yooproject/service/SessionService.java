package dev.yooproject.service;

import dev.yooproject.model.SecuritySettings;
import dev.yooproject.model.SessionRecord;
import dev.yooproject.model.SessionRecord.EndReason;
import dev.yooproject.model.SessionRecord.Method;
import dev.yooproject.model.User;
import dev.yooproject.security.Crypto;
import dev.yooproject.security.DeviceInfo;
import dev.yooproject.storage.SessionStore;
import dev.yooproject.storage.StorageException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Keeps the session history and the "stay signed in" state of this installation.
 *
 * <p>A remembered sign-in is a random 256-bit token. {@code device.dat} holds the token, the history only
 * its SHA-256. On start-up the token is checked against the history, the account, the expiry date and, if
 * the administrator wants it, the IP address. Changing or resetting a password, deactivating an account
 * or ending a session in the history makes the token useless at once.</p>
 */
public final class SessionService implements AuthService.Listener {

    private static final Logger LOG = Logger.getLogger(SessionService.class.getName());
    private static final int MAX_RECORDS = 5000;
    private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(1);

    /** Result of trying to resume a remembered sign-in. */
    public record Restore(Kind kind, User user, String email) {

        public enum Kind { RESTORED, NOTHING, IP_CHANGED, EXPIRED, ENDED, ACCOUNT_BLOCKED, PASSWORD_CHANGE }

        static Restore of(Kind kind) {
            return new Restore(kind, null, "");
        }

        public boolean restored() {
            return kind == Kind.RESTORED;
        }
    }

    private final SessionStore store;
    private final Crypto crypto;
    private final Clock clock;
    private final Supplier<SecuritySettings> rules;
    private final List<SessionRecord> records = new ArrayList<>();
    private SessionStore.Device device;
    private String currentId = "";
    private Instant lastTouch = Instant.EPOCH;

    public SessionService(SessionStore store, Crypto crypto, Clock clock, Supplier<SecuritySettings> rules)
            throws StorageException {
        this.store = store;
        this.crypto = crypto;
        this.clock = clock;
        this.rules = rules;
        records.addAll(store.load());
        try {
            device = store.device().orElse(null);
        } catch (StorageException e) {
            LOG.warning(() -> "device.dat unreadable, remembered sign-in dropped: " + e.getMessage());
            device = null;
        }
    }

    /** Housekeeping on start-up: close what the last run left open and drop old history. */
    public synchronized void startup() throws IOException {
        if (device == null) {
            device = new SessionStore.Device(UUID.randomUUID().toString(), "", "");
            store.device(device);
        }
        var now = Instant.now(clock);
        boolean changed = false;
        for (int i = 0; i < records.size(); i++) {
            var r = records.get(i);
            if (r.ended() != null || r.method() == Method.FAILED) {
                continue;
            }
            if (!r.remembered() && r.deviceId().equals(device.deviceId())) {
                records.set(i, r.end(r.lastSeen(), EndReason.APP_CLOSED));
                changed = true;
            } else if (r.expires() != null && !now.isBefore(r.expires())) {
                var expired = r.end(r.expires(), EndReason.EXPIRED);
                // Keep the hash of this device's own token until restore() has told the person why.
                records.set(i, r.id().equals(device.sessionId()) ? expired : expired.forget());
                changed = true;
            }
        }
        changed |= prune(now);
        if (changed) {
            persist();
        }
    }

    public synchronized String deviceId() {
        return device == null ? "" : device.deviceId();
    }

    public synchronized String currentId() {
        return currentId;
    }

    public synchronized Optional<SessionRecord> current() {
        return find(currentId);
    }

    /** True when this installation holds a remembered sign-in that may be worth trying. */
    public synchronized boolean hasRemembered() {
        return device != null && device.remembers() && rules.get().rememberEnabled();
    }

    public synchronized Restore restore(AuthService auth, DeviceInfo here) throws IOException {
        if (device == null || !device.remembers()) {
            return Restore.of(Restore.Kind.NOTHING);
        }
        var settings = rules.get();
        var now = Instant.now(clock);
        var record = find(device.sessionId()).orElse(null);
        if (record == null || !record.remembered() || !sameToken(record.tokenHash(), device.token())) {
            forgetDevice();
            return Restore.of(Restore.Kind.NOTHING);
        }
        var email = record.email();
        if (!settings.rememberEnabled()) {
            replace(record.end(now, EndReason.REVOKED).forget());
            forgetDevice();
            return new Restore(Restore.Kind.ENDED, null, email);
        }
        if (!record.isOpen(now)) {
            var reason = record.ended() == null ? EndReason.EXPIRED : record.reason();
            replace(record.end(now, reason).forget());
            forgetDevice();
            return new Restore(reason == EndReason.EXPIRED ? Restore.Kind.EXPIRED : Restore.Kind.ENDED, null, email);
        }
        var user = auth.find(record.userId()).orElse(null);
        if (user == null || !user.active()) {
            replace(record.end(now, EndReason.DEACTIVATED).forget());
            forgetDevice();
            return new Restore(Restore.Kind.ACCOUNT_BLOCKED, null, email);
        }
        if (user.mustChangePassword()) {
            replace(record.end(now, EndReason.PASSWORD_CHANGED).forget());
            forgetDevice();
            return new Restore(Restore.Kind.PASSWORD_CHANGE, null, user.email());
        }
        if (settings.bindToIp() && !here.sameNetwork(record.localIps(), record.publicIp())) {
            replace(record.end(now, EndReason.IP_CHANGED).forget());
            forgetDevice();
            LOG.info(() -> "Remembered sign-in refused, network changed for " + user.email());
            return new Restore(Restore.Kind.IP_CHANGED, null, user.email());
        }
        var expires = now.plus(Duration.ofDays(settings.rememberDays()));
        // Every start gets its own history entry and a fresh token; the previous token stops working.
        var token = crypto.token(32);
        var resumed = new SessionRecord(UUID.randomUUID().toString(), user.id(), user.email(), Method.REMEMBERED, now,
                now, expires, null, EndReason.NONE, Crypto.sha256(token), device.deviceId(), here.host(), here.os(),
                here.mergedLocalIps(record.localIps()), here.publicIp());
        replace(record.end(record.lastSeen(), EndReason.APP_CLOSED).forget());
        records.add(resumed);
        currentId = resumed.id();
        device = new SessionStore.Device(device.deviceId(), resumed.id(), token);
        store.device(device);
        lastTouch = now;
        persist();
        return new Restore(Restore.Kind.RESTORED, auth.recordLogin(user.id()), user.email());
    }

    /** Starts a session after a successful password check or registration. */
    public synchronized SessionRecord open(User user, Method method, boolean remember, DeviceInfo here) throws IOException {
        ensureDevice();
        var now = Instant.now(clock);
        endRememberedOnThisDevice(now);
        var settings = rules.get();
        boolean keep = remember && settings.rememberEnabled();
        String token = keep ? crypto.token(32) : "";
        var record = new SessionRecord(UUID.randomUUID().toString(), user.id(), user.email(), method, now, now,
                keep ? now.plus(Duration.ofDays(settings.rememberDays())) : null, null, EndReason.NONE,
                keep ? Crypto.sha256(token) : "", device.deviceId(), here.host(), here.os(), here.localIpText(),
                here.publicIp());
        records.add(record);
        currentId = record.id();
        device = keep ? new SessionStore.Device(device.deviceId(), record.id(), token) : device.forget();
        store.device(device);
        lastTouch = now;
        prune(now);
        persist();
        return record;
    }

    public synchronized void failed(String email, AuthException error, DeviceInfo here) {
        try {
            ensureDevice();
            var now = Instant.now(clock);
            var reason = switch (error.getMessage()) {
                case "error.login.locked" -> EndReason.LOCKED;
                case "error.login.inactive" -> EndReason.INACTIVE;
                case "error.login.unknown" -> EndReason.UNKNOWN_ACCOUNT;
                default -> EndReason.WRONG_PASSWORD;
            };
            records.add(new SessionRecord(UUID.randomUUID().toString(), error.userId(), AuthService.normalize(email),
                    Method.FAILED, now, now, null, now, reason, "", device.deviceId(), here.host(), here.os(),
                    here.localIpText(), here.publicIp()));
            prune(now);
            persist();
        } catch (IOException e) {
            LOG.warning(() -> "Failed sign-in not recorded: " + e.getMessage());
        }
    }

    /** Called about once a second from the main window; writes at most once a minute. */
    public synchronized void touch() {
        var now = Instant.now(clock);
        if (Duration.between(lastTouch, now).compareTo(TOUCH_INTERVAL) < 0) {
            return;
        }
        lastTouch = now;
        find(currentId).ifPresent(r -> {
            if (r.ended() == null) {
                replace(r.seen(now, null, null, r.expires()));
                try {
                    persist();
                } catch (IOException e) {
                    LOG.warning(() -> "Session heartbeat not saved: " + e.getMessage());
                }
            }
        });
    }

    /** True while the current session has not been ended from the history page or by a password change. */
    public synchronized boolean currentValid() {
        return find(currentId).map(r -> r.isOpen(Instant.now(clock))).orElse(false);
    }

    public synchronized void logout() throws IOException {
        var now = Instant.now(clock);
        find(currentId).ifPresent(r -> replace(r.end(now, EndReason.LOGOUT).forget()));
        currentId = "";
        forgetDevice();
        persist();
    }

    /** The app closes: a remembered session stays open for the next start, any other one ends. */
    public synchronized void appClosed() {
        var now = Instant.now(clock);
        find(currentId).ifPresent(r -> replace(r.remembered() ? r.seen(now, null, null, r.expires())
                : r.end(now, EndReason.APP_CLOSED)));
        currentId = "";
        try {
            persist();
        } catch (IOException e) {
            LOG.warning(() -> "Session end not saved: " + e.getMessage());
        }
    }

    public synchronized void revoke(String sessionId) throws IOException {
        var now = Instant.now(clock);
        find(sessionId).ifPresent(r -> replace(r.end(now, EndReason.REVOKED).forget()));
        if (device != null && sessionId.equals(device.sessionId())) {
            forgetDevice();
        }
        persist();
    }

    /** Ends every open session of a user; the session of this app run is kept when {@code keepCurrent}. */
    public synchronized int revokeAll(String userId, boolean keepCurrent, EndReason reason) throws IOException {
        var now = Instant.now(clock);
        int count = 0;
        for (int i = 0; i < records.size(); i++) {
            var r = records.get(i);
            if (r.userId().equals(userId) && r.isOpen(now) && !(keepCurrent && r.id().equals(currentId))) {
                records.set(i, r.end(now, reason).forget());
                count++;
                if (device != null && r.id().equals(device.sessionId())) {
                    forgetDevice();
                }
            }
        }
        if (count > 0) {
            persist();
        }
        return count;
    }

    /** History, newest first; {@code userId == null} returns everybody's. */
    public synchronized List<SessionRecord> history(String userId) {
        return records.stream()
                .filter(r -> userId == null || r.userId().equals(userId))
                .sorted(Comparator.comparing(SessionRecord::started).reversed())
                .toList();
    }

    @Override
    public void passwordChanged(String userId, boolean bySelf) {
        try {
            revokeAll(userId, bySelf, EndReason.PASSWORD_CHANGED);
        } catch (IOException e) {
            LOG.warning(() -> "Sessions not ended after password change: " + e.getMessage());
        }
    }

    @Override
    public void deactivated(String userId) {
        try {
            revokeAll(userId, false, EndReason.DEACTIVATED);
        } catch (IOException e) {
            LOG.warning(() -> "Sessions not ended after deactivation: " + e.getMessage());
        }
    }

    private void endRememberedOnThisDevice(Instant now) {
        if (device != null && device.remembers()) {
            find(device.sessionId()).ifPresent(r -> replace(r.end(now, EndReason.LOGOUT).forget()));
        }
    }

    private void ensureDevice() throws IOException {
        if (device == null) {
            device = new SessionStore.Device(UUID.randomUUID().toString(), "", "");
            store.device(device);
        }
    }

    private void forgetDevice() throws IOException {
        if (device != null && device.remembers()) {
            device = device.forget();
            store.device(device);
        }
    }

    private boolean prune(Instant now) {
        var cutoff = now.minus(Duration.ofDays(rules.get().historyDays()));
        int before = records.size();
        records.removeIf(r -> !r.isOpen(now) && r.lastSeen().isBefore(cutoff));
        if (records.size() > MAX_RECORDS) {
            records.sort(Comparator.comparing(SessionRecord::started));
            var open = records.stream().filter(r -> r.isOpen(now)).toList();
            var closed = new ArrayList<>(records.stream().filter(r -> !r.isOpen(now)).toList());
            while (closed.size() + open.size() > MAX_RECORDS && !closed.isEmpty()) {
                closed.removeFirst();
            }
            records.clear();
            records.addAll(closed);
            records.addAll(open);
        }
        return records.size() != before;
    }

    private Optional<SessionRecord> find(String id) {
        if (id == null || id.isEmpty()) {
            return Optional.empty();
        }
        return records.stream().filter(r -> r.id().equals(id)).findFirst();
    }

    private void replace(SessionRecord record) {
        for (int i = 0; i < records.size(); i++) {
            if (records.get(i).id().equals(record.id())) {
                records.set(i, record);
                return;
            }
        }
    }

    private void persist() throws IOException {
        store.save(records);
    }

    private static boolean sameToken(String storedHash, String token) {
        if (storedHash.isEmpty() || token.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(storedHash.getBytes(StandardCharsets.US_ASCII),
                Crypto.sha256(token).getBytes(StandardCharsets.US_ASCII));
    }
}
