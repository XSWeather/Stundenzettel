package dev.yooproject.service;

public final class AuthException extends Exception {

    private final transient Object[] arguments;

    public AuthException(String key, Object... arguments) {
        super(key);
        this.arguments = arguments.clone();
    }

    public Object[] arguments() {
        return arguments.clone();
    }
}
