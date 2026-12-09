package dev.yooproject.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Records in one SQLite database ({@code stundenzettel.db}) via JDBC.
 *
 * <p>Every record is a row whose value is the same AES-256-GCM sealed blob the file store writes, so the
 * database file reveals nothing without {@code key.bin}, and a row copied under another name fails the
 * integrity check. What SQLite adds: every save is a real transaction (WAL, {@code synchronous=FULL}),
 * the last ten versions of each record are kept in {@code record_history}, and the whole data set is a
 * single file that is easy to back up.</p>
 *
 * <pre>
 * records         (name PK, data, updated_at)              current version of each record
 * record_history  (id PK, name, data, saved_at, reason)    earlier and set-aside versions
 * meta            (key PK, value)                          schema facts, migration date
 * </pre>
 */
public final class SqliteBlobStore implements BlobStore {

    private static final Logger LOG = Logger.getLogger(SqliteBlobStore.class.getName());

    /** Schema version stored in {@code PRAGMA user_version}; raise it together with a step in {@link #migrate()}. */
    static final int SCHEMA_VERSION = 1;
    static final int HISTORY_PER_RECORD = 10;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9._-]{1,80}(/[A-Za-z0-9._-]{1,80})?");

    static final String[] SCHEMA = {
            """
            CREATE TABLE IF NOT EXISTS records (
                name       TEXT    PRIMARY KEY NOT NULL,
                data       BLOB    NOT NULL,
                updated_at INTEGER NOT NULL
            ) WITHOUT ROWID""",
            """
            CREATE TABLE IF NOT EXISTS record_history (
                id       INTEGER PRIMARY KEY AUTOINCREMENT,
                name     TEXT    NOT NULL,
                data     BLOB    NOT NULL,
                saved_at INTEGER NOT NULL,
                reason   TEXT    NOT NULL CHECK (reason IN ('previous', 'quarantined', 'imported-backup'))
            )""",
            "CREATE INDEX IF NOT EXISTS record_history_by_name ON record_history (name, id DESC)",
            """
            CREATE TABLE IF NOT EXISTS meta (
                key   TEXT PRIMARY KEY NOT NULL,
                value TEXT NOT NULL
            ) WITHOUT ROWID"""
    };

    static final String SELECT_CURRENT = "SELECT data FROM records WHERE name = ?";
    static final String SELECT_PREVIOUS = """
            SELECT data FROM record_history
            WHERE name = ? AND reason IN ('previous', 'imported-backup')
            ORDER BY id DESC LIMIT 1""";
    static final String ARCHIVE_CURRENT = """
            INSERT INTO record_history (name, data, saved_at, reason)
            SELECT name, data, ?, ? FROM records WHERE name = ?""";
    static final String UPSERT = """
            INSERT INTO records (name, data, updated_at) VALUES (?, ?, ?)
            ON CONFLICT (name) DO UPDATE SET data = excluded.data, updated_at = excluded.updated_at""";
    static final String PRUNE_HISTORY = """
            DELETE FROM record_history
            WHERE name = ? AND reason = ? AND id NOT IN (
                SELECT id FROM record_history WHERE name = ? AND reason = ? ORDER BY id DESC LIMIT ?)""";
    static final String DELETE_CURRENT = "DELETE FROM records WHERE name = ?";
    static final String INSERT_HISTORY = "INSERT INTO record_history (name, data, saved_at, reason) VALUES (?, ?, ?, ?)";
    static final String PUT_META = """
            INSERT INTO meta (key, value) VALUES (?, ?)
            ON CONFLICT (key) DO UPDATE SET value = excluded.value""";
    static final String GET_META = "SELECT value FROM meta WHERE key = ?";
    static final String COUNT_RECORDS = "SELECT COUNT(*) FROM records";

    private final Path file;
    private final Connection connection;
    private final Clock clock;

    private SqliteBlobStore(Path file, Connection connection, Clock clock) {
        this.file = file;
        this.connection = connection;
        this.clock = clock;
    }

    /**
     * Opens (and if needed creates) the database.
     *
     * @throws SQLException with SQL state {@code 08001} when no SQLite JDBC driver is on the class path
     */
    public static SqliteBlobStore open(Path file, Clock clock) throws SQLException {
        var connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try {
            try (var statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode = WAL");
                statement.execute("PRAGMA synchronous = FULL");
                statement.execute("PRAGMA secure_delete = ON");
                statement.execute("PRAGMA busy_timeout = 5000");
                statement.execute("PRAGMA foreign_keys = ON");
            }
            var store = new SqliteBlobStore(file, connection, clock);
            store.migrate();
            connection.setAutoCommit(false);
            return store;
        } catch (SQLException | RuntimeException e) {
            connection.close();
            throw e;
        }
    }

    /** True when a JDBC driver for {@code jdbc:sqlite:} is available. */
    public static boolean driverAvailable() {
        try {
            DriverManager.getDriver("jdbc:sqlite:");
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    private void migrate() throws SQLException {
        int version;
        try (var statement = connection.createStatement(); var rs = statement.executeQuery("PRAGMA user_version")) {
            version = rs.next() ? rs.getInt(1) : 0;
        }
        if (version > SCHEMA_VERSION) {
            throw new SQLException("Database schema " + version + " is newer than this program (" + SCHEMA_VERSION
                    + "). Please install the newer version of Stundenzettel.", "0A000");
        }
        if (version == SCHEMA_VERSION) {
            return;
        }
        connection.setAutoCommit(false);
        try (var statement = connection.createStatement()) {
            if (version < 1) {
                for (var sql : SCHEMA) {
                    statement.execute(sql);
                }
            }
            // Future steps: if (version < 2) { ALTER TABLE ... }
            statement.execute("PRAGMA user_version = " + SCHEMA_VERSION);
            connection.commit();
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
        putMetaNow("schema_created_at", Long.toString(clock.millis()));
    }

    @Override
    public synchronized Optional<byte[]> current(String name) throws IOException {
        return single(SELECT_CURRENT, check(name));
    }

    @Override
    public synchronized Optional<byte[]> previous(String name) throws IOException {
        return single(SELECT_PREVIOUS, check(name));
    }

    @Override
    public synchronized void put(String name, byte[] data, boolean keepPrevious) throws IOException {
        check(name);
        long now = clock.millis();
        transaction(() -> {
            if (keepPrevious) {
                try (var archive = connection.prepareStatement(ARCHIVE_CURRENT)) {
                    archive.setLong(1, now);
                    archive.setString(2, "previous");
                    archive.setString(3, name);
                    archive.executeUpdate();
                }
                prune(name, "previous", HISTORY_PER_RECORD);
            }
            try (var upsert = connection.prepareStatement(UPSERT)) {
                upsert.setString(1, name);
                upsert.setBytes(2, data);
                upsert.setLong(3, now);
                upsert.executeUpdate();
            }
        });
    }

    @Override
    public synchronized void quarantine(String name) throws IOException {
        check(name);
        long now = clock.millis();
        transaction(() -> {
            try (var archive = connection.prepareStatement(ARCHIVE_CURRENT)) {
                archive.setLong(1, now);
                archive.setString(2, "quarantined");
                archive.setString(3, name);
                archive.executeUpdate();
            }
            try (var delete = connection.prepareStatement(DELETE_CURRENT)) {
                delete.setString(1, name);
                delete.executeUpdate();
            }
            prune(name, "quarantined", HISTORY_PER_RECORD);
        });
        LOG.warning(() -> name + " set aside in record_history (quarantined)");
    }

    /** Number of current records; used to decide whether files still need to be imported. */
    public synchronized int size() throws IOException {
        try (var statement = connection.prepareStatement(COUNT_RECORDS); var rs = statement.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) {
            throw new IOException(e);
        }
    }

    public synchronized Optional<String> meta(String key) throws IOException {
        try (var statement = connection.prepareStatement(GET_META)) {
            statement.setString(1, key);
            try (var rs = statement.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IOException(e);
        }
    }

    /**
     * Imports records in one transaction: either all of them end up in the database or none.
     *
     * @param records name → current bytes
     * @param backups name → backup bytes (the old {@code .bak} files)
     */
    public synchronized void importAll(Map<String, byte[]> records, Map<String, byte[]> backups, String source)
            throws IOException {
        long now = clock.millis();
        transaction(() -> {
            for (var entry : backups.entrySet()) {
                try (var insert = connection.prepareStatement(INSERT_HISTORY)) {
                    insert.setString(1, check(entry.getKey()));
                    insert.setBytes(2, entry.getValue());
                    insert.setLong(3, now);
                    insert.setString(4, "imported-backup");
                    insert.executeUpdate();
                }
            }
            for (var entry : records.entrySet()) {
                try (var upsert = connection.prepareStatement(UPSERT)) {
                    upsert.setString(1, check(entry.getKey()));
                    upsert.setBytes(2, entry.getValue());
                    upsert.setLong(3, now);
                    upsert.executeUpdate();
                }
            }
            try (var meta = connection.prepareStatement(PUT_META)) {
                meta.setString(1, "imported_from_files_at");
                meta.setString(2, Long.toString(now));
                meta.executeUpdate();
                meta.setString(1, "imported_from");
                meta.setString(2, source);
                meta.executeUpdate();
            }
        });
    }

    /** All record names, sorted; for diagnostics and tests. */
    public synchronized List<String> names() throws IOException {
        try (var statement = connection.prepareStatement("SELECT name FROM records ORDER BY name");
             var rs = statement.executeQuery()) {
            var names = new ArrayList<String>();
            while (rs.next()) {
                names.add(rs.getString(1));
            }
            return names;
        } catch (SQLException e) {
            throw new IOException(e);
        }
    }

    @Override
    public String describe(String name) {
        return file + " → " + name;
    }

    @Override
    public String kind() {
        return "sqlite";
    }

    @Override
    public synchronized void close() throws IOException {
        try {
            if (!connection.isClosed()) {
                connection.setAutoCommit(true);
                try (var statement = connection.createStatement()) {
                    statement.execute("PRAGMA wal_checkpoint(TRUNCATE)");
                }
                connection.close();
            }
        } catch (SQLException e) {
            throw new IOException(e);
        }
    }

    private interface Work {
        void run() throws SQLException;
    }

    private void transaction(Work work) throws IOException {
        try {
            work.run();
            connection.commit();
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException rollback) {
                e.addSuppressed(rollback);
            }
            throw new IOException("SQLite: " + e.getMessage(), e);
        }
    }

    private void prune(String name, String reason, int keep) throws SQLException {
        try (var prune = connection.prepareStatement(PRUNE_HISTORY)) {
            prune.setString(1, name);
            prune.setString(2, reason);
            prune.setString(3, name);
            prune.setString(4, reason);
            prune.setInt(5, keep);
            prune.executeUpdate();
        }
    }

    private Optional<byte[]> single(String sql, String name) throws IOException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            try (var rs = statement.executeQuery()) {
                return rs.next() ? Optional.ofNullable(rs.getBytes(1)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IOException("SQLite: " + e.getMessage(), e);
        } finally {
            endReadTransaction();
        }
    }

    /** With auto-commit off, a read opens a transaction; ending it lets WAL checkpoints proceed. */
    private void endReadTransaction() {
        try {
            connection.commit();
        } catch (SQLException ignored) {
            // nothing was open
        }
    }

    private void putMetaNow(String key, String value) throws SQLException {
        try (var meta = connection.prepareStatement(PUT_META)) {
            meta.setString(1, key);
            meta.setString(2, value);
            meta.executeUpdate();
        }
    }

    private static String check(String name) {
        if (name == null || !NAME.matcher(name).matches() || name.contains("..")) {
            throw new IllegalArgumentException("invalid record name: " + name);
        }
        return name;
    }
}
