package dev.yooproject.storage;

import dev.yooproject.security.Crypto;
import dev.yooproject.security.TamperedDataException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Encrypted records by name. Each record is sealed with AES-256-GCM; its name is part of the authenticated
 * data, so a record cannot be moved under another name. Where the bytes live is up to the {@link BlobStore}
 * (SQLite database or files).
 */
public final class Vault {

    private static final Logger LOG = Logger.getLogger(Vault.class.getName());
    private static final byte[] MAGIC = {'S', 'Z', 'V', 2};

    private final BlobStore store;
    private final Crypto crypto;

    public Vault(BlobStore store, Crypto crypto) {
        this.store = store;
        this.crypto = crypto;
    }

    /** File storage in {@code directory}, as in earlier versions. */
    public Vault(Path directory, Crypto crypto) {
        this(new FileBlobStore(directory), crypto);
    }

    public BlobStore store() {
        return store;
    }

    public synchronized Optional<String> read(String name) throws StorageException {
        Optional<byte[]> current;
        try {
            current = store.current(name);
        } catch (IOException e) {
            throw new StorageException("error.storage.read", store.describe(name), e);
        }
        if (current.isEmpty()) {
            var backup = previous(name);
            return backup.isPresent() ? Optional.of(open(backup.get(), name)) : Optional.empty();
        }
        try {
            return Optional.of(open(current.get(), name));
        } catch (StorageException e) {
            var backup = previous(name);
            if (backup.isPresent()) {
                LOG.warning(() -> name + " is unreadable, falling back to the previous version");
                var content = open(backup.get(), name);
                try {
                    store.quarantine(name);
                } catch (IOException q) {
                    LOG.warning(() -> "Could not set " + name + " aside: " + q.getMessage());
                }
                return Optional.of(content);
            }
            throw e;
        }
    }

    public synchronized void write(String name, String content) throws IOException {
        var sealed = crypto.encrypt(content.getBytes(StandardCharsets.UTF_8), aad(name));
        var data = new byte[MAGIC.length + sealed.length];
        System.arraycopy(MAGIC, 0, data, 0, MAGIC.length);
        System.arraycopy(sealed, 0, data, MAGIC.length, sealed.length);
        // Only an intact version is worth keeping as backup; a damaged one must not replace a good backup.
        boolean keepPrevious = store.current(name).map(old -> isReadable(old, name)).orElse(false);
        store.put(name, data, keepPrevious);
    }

    private Optional<byte[]> previous(String name) throws StorageException {
        try {
            return store.previous(name);
        } catch (IOException e) {
            throw new StorageException("error.storage.read", store.describe(name), e);
        }
    }

    private String open(byte[] data, String name) throws StorageException {
        try {
            if (data.length < MAGIC.length || !Arrays.equals(Arrays.copyOf(data, MAGIC.length), MAGIC)) {
                throw new TamperedDataException();
            }
            var plain = crypto.decrypt(Arrays.copyOfRange(data, MAGIC.length, data.length), aad(name));
            return new String(plain, StandardCharsets.UTF_8);
        } catch (TamperedDataException e) {
            throw new StorageException("error.storage.tampered", store.describe(name), e);
        }
    }

    private boolean isReadable(byte[] data, String name) {
        try {
            open(data, name);
            return true;
        } catch (StorageException e) {
            return false;
        }
    }

    private static byte[] aad(String name) {
        return ("stundenzettel:" + name).getBytes(StandardCharsets.UTF_8);
    }
}
