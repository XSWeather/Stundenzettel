package dev.yooproject.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;

public final class MasterKey {

    private static final int LENGTH = 32;

    private MasterKey() {
    }

    public static byte[] loadOrCreate(Path file, SecureRandom random) throws IOException {
        if (Files.exists(file)) {
            var key = Files.readAllBytes(file);
            if (key.length != LENGTH) {
                throw new IOException("error.storage.key");
            }
            return key;
        }
        Files.createDirectories(file.getParent());
        var key = new byte[LENGTH];
        random.nextBytes(key);
        Files.write(file, key, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        protect(file);
        return key;
    }

    private static void protect(Path file) throws IOException {
        var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class);
        if (posix != null) {
            posix.setPermissions(PosixFilePermissions.fromString("rw-------"));
            return;
        }
        var dos = Files.getFileAttributeView(file, DosFileAttributeView.class);
        if (dos != null) {
            dos.setHidden(true);
        }
    }
}
