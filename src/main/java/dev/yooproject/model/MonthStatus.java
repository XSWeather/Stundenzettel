package dev.yooproject.model;

public enum MonthStatus {
    OPEN,
    SUBMITTED,
    APPROVED;

    public boolean isLocked() {
        return this != OPEN;
    }
}
