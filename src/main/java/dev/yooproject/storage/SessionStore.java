package dev.yooproject.storage;

import dev.yooproject.model.SessionRecord;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Encrypted session history ({@code sessions.dat}) and the remembered sign-in of this installation
 * ({@code device.dat}). Only the SHA-256 of a remember token is kept in the history; the token itself
 * lives in {@code device.dat}, which is encrypted as well.
 */
public final class SessionStore {

    private static final String SESSIONS = "sessions.dat";
    private static final String DEVICE = "device.dat";

    /** What this installation remembers between starts. */
    public record Device(String deviceId, String sessionId, String token) {

        public Device {
            deviceId = deviceId == null ? "" : deviceId;
            sessionId = sessionId == null ? "" : sessionId;
            token = token == null ? "" : token;
        }

        public boolean remembers() {
            return !sessionId.isEmpty() && !token.isEmpty();
        }

        public Device forget() {
            return new Device(deviceId, "", "");
        }
    }

    private final Vault vault;

    public SessionStore(Vault vault) {
        this.vault = vault;
    }

    public List<SessionRecord> load() throws StorageException {
        var content = vault.read(SESSIONS);
        if (content.isEmpty()) {
            return List.of();
        }
        var records = new ArrayList<SessionRecord>();
        int lineNumber = 0;
        try {
            for (var line : content.get().split("\n")) {
                lineNumber++;
                if (line.isBlank()) {
                    continue;
                }
                var f = LineCodec.split(line);
                if (!"S".equals(f.getFirst()) || f.size() < 16) {
                    throw new IllegalStateException("unknown record " + f.getFirst());
                }
                records.add(new SessionRecord(f.get(1), f.get(2), f.get(3), SessionRecord.Method.valueOf(f.get(4)),
                        instant(f.get(5)), instant(f.get(6)), instant(f.get(7)), instant(f.get(8)),
                        SessionRecord.EndReason.valueOf(f.get(9)), f.get(10), f.get(11), f.get(12), f.get(13),
                        f.get(14), f.get(15)));
            }
        } catch (RuntimeException e) {
            throw new StorageException("error.storage.corrupt", SESSIONS + ":" + lineNumber, e);
        }
        return records;
    }

    public void save(List<SessionRecord> records) throws IOException {
        var out = new StringBuilder(records.size() * 200 + 16);
        for (var r : records) {
            out.append(LineCodec.join("S", r.id(), r.userId(), r.email(), r.method().name(), millis(r.started()),
                    millis(r.lastSeen()), millis(r.expires()), millis(r.ended()), r.reason().name(), r.tokenHash(),
                    r.deviceId(), r.host(), r.os(), r.localIps(), r.publicIp())).append('\n');
        }
        vault.write(SESSIONS, out.toString());
    }

    public Optional<Device> device() throws StorageException {
        var content = vault.read(DEVICE);
        if (content.isEmpty()) {
            return Optional.empty();
        }
        var f = LineCodec.split(content.get().strip());
        if (f.size() < 4 || !"D".equals(f.getFirst())) {
            throw new StorageException("error.storage.corrupt", DEVICE, null);
        }
        return Optional.of(new Device(f.get(1), f.get(2), f.get(3)));
    }

    public void device(Device device) throws IOException {
        vault.write(DEVICE, LineCodec.join("D", device.deviceId(), device.sessionId(), device.token()) + "\n");
    }

    private static String millis(Instant instant) {
        return instant == null ? "" : Long.toString(instant.toEpochMilli());
    }

    private static Instant instant(String millis) {
        return millis.isEmpty() ? null : Instant.ofEpochMilli(Long.parseLong(millis));
    }
}
