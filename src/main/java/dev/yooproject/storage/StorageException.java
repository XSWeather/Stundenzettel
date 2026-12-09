package dev.yooproject.storage;

import java.io.IOException;

public final class StorageException extends IOException {

    private final String file;

    public StorageException(String key, String file, Throwable cause) {
        super(key, cause);
        this.file = file;
    }

    public String file() {
        return file;
    }
}
