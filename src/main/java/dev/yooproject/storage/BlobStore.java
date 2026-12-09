package dev.yooproject.storage;

import java.io.IOException;
import java.util.Optional;

/**
 * Where the encrypted records of the {@link Vault} physically live.
 *
 * <p>The store only moves opaque bytes. Encryption, the integrity check and the decision whether the
 * previous version is worth keeping stay in the vault, so every backend is exactly as safe as the others.</p>
 */
public interface BlobStore extends AutoCloseable {

    /** The current version of a record. */
    Optional<byte[]> current(String name) throws IOException;

    /** The most recent earlier version (the backup), if any. */
    Optional<byte[]> previous(String name) throws IOException;

    /**
     * Replaces a record atomically. With {@code keepPrevious} the version being replaced becomes the backup;
     * without it (because it is damaged) the existing backup stays as it is.
     */
    void put(String name, byte[] data, boolean keepPrevious) throws IOException;

    /** Sets a damaged current version aside so it can be inspected, and removes it from use. */
    void quarantine(String name) throws IOException;

    /** Human-readable location of a record for error messages, e.g. a path. */
    String describe(String name);

    /** Short name of the backend for the log and the about page. */
    String kind();

    @Override
    default void close() throws IOException {
    }
}
