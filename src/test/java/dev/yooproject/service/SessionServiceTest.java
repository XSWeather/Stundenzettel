package dev.yooproject.service;

import dev.yooproject.model.SecuritySettings;
import dev.yooproject.model.SessionRecord;
import dev.yooproject.model.User;
import dev.yooproject.security.Crypto;
import dev.yooproject.security.DeviceInfo;
import dev.yooproject.security.MasterKey;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.storage.Repository;
import dev.yooproject.storage.SessionStore;
import dev.yooproject.storage.Vault;
import dev.yooproject.testing.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Angemeldet bleiben und IP-Bindung")
class SessionServiceTest {

    @TempDir
    Path dir;

    private MutableClock clock;
    private Vault vault;
    private Crypto crypto;
    private AuthService auth;
    private User bob;
    private SecuritySettings rules = SecuritySettings.defaults();

    private static final DeviceInfo OFFICE = new DeviceInfo("pc1", "Linux", List.of("192.168.1.20"), "");

    @BeforeEach
    void setUp() throws Exception {
        clock = new MutableClock(LocalDateTime.of(2026, 12, 8, 9, 0));
        var random = new SecureRandom();
        crypto = new Crypto(MasterKey.loadOrCreate(dir.resolve("key.bin"), random), random);
        vault = new Vault(dir, crypto);
        auth = new AuthService(new Repository(vault), new PasswordHasher(random), random, clock);
        auth.register("Anna", "anna@firma.de", "Sicher#2026x".toCharArray(), rules, null);
        bob = auth.register("Bob", "bob@firma.de", "Sicher#2026x".toCharArray(), rules, null);
    }

    /** Simulates a new start of the program. */
    private SessionService start() throws Exception {
        var sessions = new SessionService(new SessionStore(vault), crypto, clock, () -> rules);
        sessions.startup();
        auth.listener(sessions);
        return sessions;
    }

    private void rememberedSignIn(DeviceInfo device) throws Exception {
        var sessions = start();
        sessions.open(bob, SessionRecord.Method.PASSWORD, true, device);
        sessions.appClosed();
    }

    @Test
    @DisplayName("Gleiche IP am nächsten Morgen → ohne Passwort angemeldet")
    void restoredOnSameNetwork() throws Exception {
        rememberedSignIn(OFFICE);
        clock.advance(Duration.ofHours(15));
        var result = start().restore(auth, new DeviceInfo("pc1", "Linux", List.of("192.168.1.20", "10.0.0.5"), ""));
        assertTrue(result.restored());
        assertEquals(bob.id(), result.user().id());
    }

    @Test
    @DisplayName("Neue IP → Passwort nötig, gespeicherte Anmeldung wird gelöscht")
    void refusedOnNewIp() throws Exception {
        rememberedSignIn(OFFICE);
        var sessions = start();
        var result = sessions.restore(auth, new DeviceInfo("pc1", "Linux", List.of("172.16.0.9"), ""));
        assertEquals(SessionService.Restore.Kind.IP_CHANGED, result.kind());
        assertFalse(sessions.hasRemembered());
    }

    @Test
    @DisplayName("Gleiche öffentliche IP reicht, auch wenn sich die lokale geändert hat")
    void samePublicIpIsEnough() throws Exception {
        rememberedSignIn(new DeviceInfo("pc1", "Linux", List.of("192.168.1.20"), "203.0.113.7"));
        assertTrue(start().restore(auth, new DeviceInfo("pc1", "Linux", List.of("10.9.9.9"), "203.0.113.7")).restored());
    }

    @Test
    @DisplayName("Ohne IP-Bindung klappt es überall")
    void withoutBindingAnywhere() throws Exception {
        rules = new SecuritySettings(true, 30, false, false, false, "", "", 180);
        rememberedSignIn(OFFICE);
        assertTrue(start().restore(auth, new DeviceInfo("x", "y", List.of("8.8.8.8"), "")).restored());
    }

    @Test
    @DisplayName("Nach 30 Tagen abgelaufen")
    void expiresAfterThirtyDays() throws Exception {
        rememberedSignIn(OFFICE);
        clock.advance(Duration.ofDays(31));
        assertEquals(SessionService.Restore.Kind.EXPIRED, start().restore(auth, OFFICE).kind());
    }

    @Test
    @DisplayName("Jeder Start verlängert die Frist (gleitend)")
    void slidingExpiry() throws Exception {
        rememberedSignIn(OFFICE);
        for (int i = 0; i < 4; i++) {
            clock.advance(Duration.ofDays(20));
            var sessions = start();
            assertTrue(sessions.restore(auth, OFFICE).restored(), "start " + i);
            sessions.appClosed();
        }
    }

    @Test
    @DisplayName("Passwort-Reset durch die Verwaltung beendet alle Sitzungen")
    void resetEndsSessions() throws Exception {
        rememberedSignIn(OFFICE);
        auth.resetPassword(bob.id());
        assertEquals(SessionService.Restore.Kind.NOTHING, start().restore(auth, OFFICE).kind());
    }

    @Test
    @DisplayName("Fehlversuche landen im Verlauf")
    void failedAttemptsAreRecorded() throws Exception {
        var sessions = start();
        sessions.failed("bob@firma.de", new AuthException("error.login.invalid"), OFFICE);
        var failed = sessions.history(null).stream().filter(r -> r.method() == SessionRecord.Method.FAILED).toList();
        assertEquals(1, failed.size());
        assertEquals(SessionRecord.EndReason.WRONG_PASSWORD, failed.get(0).reason());
        assertEquals("192.168.1.20", failed.get(0).localIps());
    }
}
