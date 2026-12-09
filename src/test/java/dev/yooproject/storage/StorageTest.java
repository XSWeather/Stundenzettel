package dev.yooproject.storage;

import dev.yooproject.security.Crypto;
import dev.yooproject.security.MasterKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@DisplayName("Verschlüsselte Speicherung: Dateien und SQLite")
class StorageTest {

    @TempDir
    Path dir;

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (var c : open) {
            c.close();
        }
        System.clearProperty("stundenzettel.storage");
    }

    private Crypto crypto() throws IOException {
        var random = new SecureRandom();
        return new Crypto(MasterKey.loadOrCreate(dir.resolve("key.bin"), random), random);
    }

    private SqliteBlobStore sqlite() throws Exception {
        assumeTrue(SqliteBlobStore.driverAvailable(), "sqlite-jdbc is not on the test class path");
        var store = SqliteBlobStore.open(dir.resolve(Storage.DATABASE), Clock.systemUTC());
        open.add(store);
        return store;
    }

    private void roundTrip(BlobStore store) throws Exception {
        var vault = new Vault(store, crypto());
        assertTrue(vault.read("users.dat").isEmpty());
        vault.write("users.dat", "U;erste Version");
        vault.write("users.dat", "U;zweite Version – äöü ✓");
        vault.write("accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat", "A;konto");
        assertEquals("U;zweite Version – äöü ✓", vault.read("users.dat").orElseThrow());
        assertEquals("A;konto", vault.read("accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat").orElseThrow());
        var previous = store.previous("users.dat").orElseThrow();
        assertFalse(new String(previous, StandardCharsets.ISO_8859_1).contains("erste"), "backups are encrypted too");
    }

    private void fallsBackToPreviousVersion(BlobStore store) throws Exception {
        var vault = new Vault(store, crypto());
        vault.write("org.dat", "O;gut");
        vault.write("org.dat", "O;auch gut");
        var damaged = store.current("org.dat").orElseThrow();
        damaged[damaged.length - 1] ^= 1;
        store.put("org.dat", damaged, false);
        assertEquals("O;gut", vault.read("org.dat").orElseThrow(), "damaged record → previous version");
        assertTrue(store.current("org.dat").isEmpty(), "damaged record is set aside");
    }

    private void recordCannotBeMovedToAnotherName(BlobStore store) throws Exception {
        var vault = new Vault(store, crypto());
        vault.write("accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat", "A;Anna");
        var annasBytes = store.current("accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat").orElseThrow();
        store.put("accounts/7c9e6679-7425-40de-944b-e07fc1f90ae7.dat", annasBytes, false);
        var error = assertThrows(StorageException.class,
                () -> vault.read("accounts/7c9e6679-7425-40de-944b-e07fc1f90ae7.dat"));
        assertEquals("error.storage.tampered", error.getMessage());
    }

    @Test
    void filesRoundTrip() throws Exception {
        roundTrip(new FileBlobStore(dir));
        assertTrue(Files.exists(dir.resolve("users.dat.bak")));
    }

    @Test
    void filesFallBack() throws Exception {
        fallsBackToPreviousVersion(new FileBlobStore(dir));
    }

    @Test
    void filesBindRecordToName() throws Exception {
        recordCannotBeMovedToAnotherName(new FileBlobStore(dir));
    }

    @Test
    void fileStoreRejectsPathTraversal() {
        var store = new FileBlobStore(dir);
        assertThrows(IllegalArgumentException.class, () -> store.put("../outside.dat", new byte[1], false));
    }

    @Test
    void sqliteRoundTrip() throws Exception {
        roundTrip(sqlite());
    }

    @Test
    void sqliteFallBack() throws Exception {
        fallsBackToPreviousVersion(sqlite());
    }

    @Test
    void sqliteBindsRecordToName() throws Exception {
        recordCannotBeMovedToAnotherName(sqlite());
    }

    @Test
    @DisplayName("SQLite behält die letzten 10 Versionen je Datensatz")
    void sqliteKeepsTenVersions() throws Exception {
        var store = sqlite();
        for (int i = 0; i < 25; i++) {
            store.put("structure.dat", new byte[]{(byte) i}, true);
        }
        assertArrayEquals(new byte[]{24}, store.current("structure.dat").orElseThrow());
        assertArrayEquals(new byte[]{23}, store.previous("structure.dat").orElseThrow());
        assertEquals(SqliteBlobStore.HISTORY_PER_RECORD, countHistory(store));
    }

    @Test
    void sqliteRejectsBadNames() throws Exception {
        var store = sqlite();
        assertThrows(IllegalArgumentException.class, () -> store.put("../x.dat", new byte[1], false));
        assertThrows(IllegalArgumentException.class, () -> store.put("a'; DROP TABLE records; --", new byte[1], false));
    }

    @Test
    @DisplayName("Daten überleben Schließen und erneutes Öffnen")
    void sqlitePersists() throws Exception {
        var store = sqlite();
        store.put("users.dat", new byte[]{1, 2, 3}, false);
        store.close();
        open.remove(store);
        var again = SqliteBlobStore.open(dir.resolve(Storage.DATABASE), Clock.systemUTC());
        open.add(again);
        assertArrayEquals(new byte[]{1, 2, 3}, again.current("users.dat").orElseThrow());
        assertTrue(again.meta("schema_created_at").isPresent());
    }

    @Test
    @DisplayName("Umstieg: vorhandene .dat-Dateien wandern einmalig in die Datenbank")
    void migrationFromFiles() throws Exception {
        assumeTrue(SqliteBlobStore.driverAvailable(), "sqlite-jdbc is not on the test class path");
        var crypto = crypto();
        var files = new Vault(new FileBlobStore(dir), crypto);
        files.write("users.dat", "U;alt");
        files.write("users.dat", "U;neu");
        files.write("org.dat", "O;firma");
        files.write("accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat", "A;konto");
        Files.writeString(dir.resolve("ui.properties"), "language=de");

        var store = Storage.open(dir, Clock.systemUTC());
        open.add(store);
        assertEquals("sqlite", store.kind());
        var vault = new Vault(store, crypto);
        assertEquals("U;neu", vault.read("users.dat").orElseThrow());
        assertEquals("O;firma", vault.read("org.dat").orElseThrow());
        assertEquals("A;konto", vault.read("accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat").orElseThrow());
        assertTrue(store.previous("users.dat").isPresent(), ".bak imported as history");

        assertFalse(Files.exists(dir.resolve("users.dat")), "files moved away");
        assertTrue(Files.exists(dir.resolve("ui.properties")), "preferences stay a file");
        try (var list = Files.list(dir)) {
            var archive = list.filter(p -> p.getFileName().toString().startsWith("files-before-sqlite-")).findFirst();
            assertTrue(archive.isPresent());
            assertTrue(Files.exists(archive.get().resolve("accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat")));
        }
        assertEquals(0, Storage.importFilesOnce(dir, (SqliteBlobStore) store, Clock.systemUTC()), "only once");
    }

    @Test
    @DisplayName("Dateimodus wird verweigert, sobald eine Datenbank existiert")
    void fileModeRefusedWhenDatabaseExists() throws Exception {
        Files.writeString(dir.resolve(Storage.DATABASE), "");
        System.setProperty("stundenzettel.storage", "files");
        var error = assertThrows(StorageException.class, () -> Storage.open(dir, Clock.systemUTC()));
        assertEquals("error.storage.dbExists", error.getMessage());
    }

    @Test
    void fileModeWithoutDatabase() throws Exception {
        System.setProperty("stundenzettel.storage", "files");
        assertEquals("files", Storage.open(dir, Clock.systemUTC()).kind());
    }

    @Test
    void recordFilesAreFoundButOthersIgnored() throws Exception {
        Files.createDirectories(dir.resolve("accounts"));
        for (var name : List.of("users.dat", "org.dat.bak", "accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat",
                "accounts/not-a-uuid.dat", "key.bin", "notes.txt", "users.dat.tampered-1")) {
            Files.writeString(dir.resolve(name), "x");
        }
        assertEquals(List.of("accounts/0f8fad5b-d9cb-469f-a165-70867728950e.dat", "org.dat", "users.dat"),
                Storage.recordFiles(dir));
    }

    /** Reads the history table through a second connection, as an outside tool would. */
    private int countHistory(SqliteBlobStore store) throws Exception {
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + dir.resolve(Storage.DATABASE));
             var s = c.createStatement();
             var rs = s.executeQuery("SELECT COUNT(*) FROM record_history WHERE name = 'structure.dat'")) {
            return rs.next() ? rs.getInt(1) : -1;
        }
    }
}
