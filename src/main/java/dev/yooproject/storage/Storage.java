package dev.yooproject.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Chooses the storage backend at start-up and moves data from files into SQLite once.
 *
 * <p>Default is SQLite ({@code stundenzettel.db}). The system property {@code stundenzettel.storage=files}
 * keeps the one-file-per-record layout. If the SQLite driver is missing, the program falls back to files only
 * as long as no database exists yet; once data lives in the database, starting without the driver is refused,
 * because silently reading the old files would show stale data.</p>
 */
public final class Storage {

    private static final Logger LOG = Logger.getLogger(Storage.class.getName());
    public static final String DATABASE = "stundenzettel.db";
    private static final Pattern RECORD = Pattern.compile("[A-Za-z0-9._-]+\\.dat");
    private static final Pattern ACCOUNT = Pattern.compile("[0-9a-fA-F-]{36}\\.dat");

    private Storage() {
    }

    public static BlobStore open(Path directory, Clock clock) throws StorageException {
        var mode = System.getProperty("stundenzettel.storage", "sqlite").strip().toLowerCase(Locale.ROOT);
        var database = directory.resolve(DATABASE);
        if (mode.equals("files")) {
            if (Files.exists(database)) {
                throw new StorageException("error.storage.dbExists", database.toString(), null);
            }
            return new FileBlobStore(directory);
        }
        if (!SqliteBlobStore.driverAvailable()) {
            if (Files.exists(database)) {
                throw new StorageException("error.storage.driver", database.toString(), null);
            }
            LOG.warning("SQLite JDBC driver not on the class path – using files. Add sqlite-jdbc to use the database.");
            return new FileBlobStore(directory);
        }
        try {
            Files.createDirectories(directory);
            var store = SqliteBlobStore.open(database, clock);
            importFilesOnce(directory, store, clock);
            return store;
        } catch (SQLException | IOException e) {
            throw new StorageException("error.storage.database", database.toString(), e);
        }
    }

    /**
     * Copies {@code *.dat} records (and their {@code .bak}) into an empty database in one transaction, then moves
     * the files into {@code files-before-sqlite-<date>}. The files are never deleted.
     */
    static int importFilesOnce(Path directory, SqliteBlobStore store, Clock clock) throws IOException {
        if (store.meta("imported_from_files_at").isPresent() || store.size() > 0) {
            return 0;
        }
        var found = recordFiles(directory);
        if (found.isEmpty()) {
            return 0;
        }
        var records = new LinkedHashMap<String, byte[]>();
        var backups = new LinkedHashMap<String, byte[]>();
        var moved = new ArrayList<Path>();
        for (var name : found) {
            var file = directory.resolve(name);
            var backup = FileBlobStore.backupOf(file);
            if (Files.exists(file)) {
                records.put(name, Files.readAllBytes(file));
                moved.add(file);
            }
            if (Files.exists(backup)) {
                backups.put(name, Files.readAllBytes(backup));
                moved.add(backup);
            }
        }
        store.importAll(records, backups, directory.toString());
        LOG.info(() -> "Imported " + records.size() + " records and " + backups.size() + " backups into " + DATABASE);

        var stamp = LocalDateTime.now(clock).format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        var archive = directory.resolve("files-before-sqlite-" + stamp);
        for (var file : moved) {
            try {
                var target = archive.resolve(directory.relativize(file));
                Files.createDirectories(target.getParent());
                Files.move(file, target);
            } catch (IOException e) {
                // The database is already the source of truth; a file left behind is harmless.
                LOG.warning(() -> "Could not move " + file + " after import: " + e.getMessage());
            }
        }
        return records.size();
    }

    /** Record names ({@code users.dat}, {@code accounts/<id>.dat}, …) that exist as file or backup. */
    static List<String> recordFiles(Path directory) throws IOException {
        var names = new java.util.TreeSet<String>();
        collect(directory, "", RECORD, names);
        var accounts = directory.resolve("accounts");
        if (Files.isDirectory(accounts)) {
            collect(accounts, "accounts/", ACCOUNT, names);
        }
        return List.copyOf(names);
    }

    private static void collect(Path folder, String prefix, Pattern pattern, java.util.Set<String> names) throws IOException {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (var stream = Files.list(folder)) {
            for (var path : stream.toList()) {
                if (!Files.isRegularFile(path)) {
                    continue;
                }
                var file = path.getFileName().toString();
                var base = file.endsWith(".bak") ? file.substring(0, file.length() - 4) : file;
                if (pattern.matcher(base).matches()) {
                    names.add(prefix + base);
                }
            }
        }
    }
}
