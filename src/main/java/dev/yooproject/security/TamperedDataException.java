package dev.yooproject.security;

public final class TamperedDataException extends Exception {

    public TamperedDataException() {
        super("error.storage.tampered");
    }
}
