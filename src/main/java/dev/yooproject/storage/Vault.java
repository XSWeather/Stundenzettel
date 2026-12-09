package dev.yooproject.storage;

import dev.yooproject.security.Crypto;
import dev.yooproject.security.TamperedDataException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.logging.Logger;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

public final class Vault {

    private static final Logger LOG = Logger.getLogger(Vault.class.getName());
    private static final byte[] MAGIC = {'S', 'Z', 'V', 2};

    private final Path directory;
    private final Crypto crypto;

    public Vault(Path directory, Crypto crypto) {
        this.directory = directory;
        this.crypto = crypto;
    }

    public Path directory() {
        return directory;
    }

    public synchronized Optional<String> read(String name) throws StorageException {
        var file = directory.resolve(name);
        var backup = backupOf(file);
        if (Files.notExists(file)) {
            return Files.exists(backup) ? Optional.of(open(backup, name)) : Optional.empty();
        }
        try {
            return Optional.of(open(file, name));
        } catch (StorageException e) {
            if (Files.exists(backup)) {
                LOG.warning(() -> name + " is unreadable, falling back to backup");
                var content = open(backup, name);
                quarantine(file);
                return Optional.of(content);
            }
            throw e;
        }
    }

    public synchronized void write(String name, String content) throws IOException {
        var file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        var sealed = crypto.encrypt(content.getBytes(StandardCharsets.UTF_8), aad(name));
        var data = new byte[MAGIC.length + sealed.length];
        System.arraycopy(MAGIC, 0, data, 0, MAGIC.length);
        System.arraycopy(sealed, 0, data, MAGIC.length, sealed.length);

        var temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
        try {
            Files.write(temp, data);
            if (Files.exists(file) && isReadable(file, name)) {
                Files.copy(file, backupOf(file), REPLACE_EXISTING);
            }
            try {
                Files.move(temp, file, REPLACE_EXISTING, ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private String open(Path file, String name) throws StorageException {
        try {
            var data = Files.readAllBytes(file);
            if (data.length < MAGIC.length || !Arrays.equals(Arrays.copyOf(data, MAGIC.length), MAGIC)) {
                throw new TamperedDataException();
            }
            var plain = crypto.decrypt(Arrays.copyOfRange(data, MAGIC.length, data.length), aad(name));
            return new String(plain, StandardCharsets.UTF_8);
        } catch (TamperedDataException e) {
            throw new StorageException("error.storage.tampered", file.toString(), e);
        } catch (IOException e) {
            throw new StorageException("error.storage.read", file.toString(), e);
        }
    }

    private boolean isReadable(Path file, String name) {
        try {
            open(file, name);
            return true;
        } catch (StorageException e) {
            return false;
        }
    }

    private static void quarantine(Path file) {
        try {
            Files.move(file, file.resolveSibling(file.getFileName() + ".tampered-" + System.currentTimeMillis()));
        } catch (IOException e) {
            LOG.warning(() -> "Could not move " + file + ": " + e.getMessage());
        }
    }

    private static Path backupOf(Path file) {
        return file.resolveSibling(file.getFileName() + ".bak");
    }

    private static byte[] aad(String name) {
        return ("stundenzettel:" + name).getBytes(StandardCharsets.UTF_8);
    }
}
