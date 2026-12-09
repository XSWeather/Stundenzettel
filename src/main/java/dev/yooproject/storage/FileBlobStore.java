package dev.yooproject.storage;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.logging.Logger;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/** One file per record, written atomically, with the previous version kept as {@code .bak} (storage of 2.0/2.1). */
public final class FileBlobStore implements BlobStore {

    private static final Logger LOG = Logger.getLogger(FileBlobStore.class.getName());

    private final Path directory;

    public FileBlobStore(Path directory) {
        this.directory = directory;
    }

    @Override
    public Optional<byte[]> current(String name) throws IOException {
        var file = file(name);
        return Files.exists(file) ? Optional.of(Files.readAllBytes(file)) : Optional.empty();
    }

    @Override
    public Optional<byte[]> previous(String name) throws IOException {
        var backup = backupOf(file(name));
        return Files.exists(backup) ? Optional.of(Files.readAllBytes(backup)) : Optional.empty();
    }

    @Override
    public void put(String name, byte[] data, boolean keepPrevious) throws IOException {
        var file = file(name);
        Files.createDirectories(file.getParent());
        var temp = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
        try {
            Files.write(temp, data);
            if (keepPrevious && Files.exists(file)) {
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

    @Override
    public void quarantine(String name) {
        var file = file(name);
        try {
            Files.move(file, file.resolveSibling(file.getFileName() + ".tampered-" + System.currentTimeMillis()));
        } catch (IOException e) {
            LOG.warning(() -> "Could not move " + file + ": " + e.getMessage());
        }
    }

    @Override
    public String describe(String name) {
        return file(name).toString();
    }

    @Override
    public String kind() {
        return "files";
    }

    private Path file(String name) {
        var file = directory.resolve(name).normalize();
        if (!file.startsWith(directory.normalize())) {
            throw new IllegalArgumentException("record name leaves the data directory: " + name);
        }
        return file;
    }

    static Path backupOf(Path file) {
        return file.resolveSibling(file.getFileName() + ".bak");
    }
}
