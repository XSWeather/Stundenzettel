package dev.yooproject.service;

public final class LockedException extends IllegalStateException {

    public LockedException(String key) {
        super(key);
    }
}
