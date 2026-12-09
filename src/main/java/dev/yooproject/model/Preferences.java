package dev.yooproject.model;

public record Preferences(boolean overtimeWarnings, boolean notifications) {

    public static Preferences defaults() {
        return new Preferences(true, true);
    }
}
