package dev.yooproject.service;

public final class AuthException extends Exception {

    private final transient Object[] arguments;
    private String userId = "";

    public AuthException(String key, Object... arguments) {
        super(key);
        this.arguments = arguments.clone();
    }

    AuthException forUser(String id) {
        this.userId = id == null ? "" : id;
        return this;
    }

    public Object[] arguments() {
        return arguments.clone();
    }

    /** Account the failed attempt was aimed at, empty when the e-mail address is unknown. */
    public String userId() {
        return userId;
    }
}
