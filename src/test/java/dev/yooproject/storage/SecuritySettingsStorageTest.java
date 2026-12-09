package dev.yooproject.storage;

import dev.yooproject.model.OrgSettings;
import dev.yooproject.model.SecuritySettings;
import dev.yooproject.security.Crypto;
import dev.yooproject.security.MasterKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecuritySettingsStorageTest {

    @TempDir
    Path dir;

    private Vault vault() throws Exception {
        var random = new SecureRandom();
        return new Vault(dir, new Crypto(MasterKey.loadOrCreate(dir.resolve("key.bin"), random), random));
    }

    @Test
    void autoLockRoundTrip() throws Exception {
        var repo = new Repository(vault());
        var sec = new SecuritySettings(true, 30, true, false, false, "", "", 180, 5);
        repo.saveOrg(OrgSettings.defaults("secret-0123456789abcdef0123456789").withSecurity(sec));
        assertEquals(5, repo.loadOrg().orElseThrow().security().autoLockMinutes());
    }

    @Test
    void settingsOfVersion21GetDefaultAutoLock() throws Exception {
        var vault = vault();
        vault.write("org.dat", "O;Firma;10;true;false;600\nX;NONE;;587;STARTTLS;;;;;;;secret\n"
                + "Y;true;30;true;false;false;;;180\n");
        assertEquals(SecuritySettings.DEFAULT_AUTO_LOCK,
                new Repository(vault).loadOrg().orElseThrow().security().autoLockMinutes());
    }

    @Test
    void autoLockRange() {
        assertThrows(IllegalArgumentException.class,
                () -> new SecuritySettings(true, 30, true, false, false, "", "", 180, 241));
    }
}
