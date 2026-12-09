package dev.yooproject.model;

public enum DayType {
    WORK(false, false, true),
    HOME_OFFICE(false, false, true),
    BUSINESS_TRIP(false, false, true),
    VACATION(true, true, false),
    SICK(true, true, false),
    FLEX_DAY(false, true, false);

    private final boolean exempt;
    private final boolean absence;
    private final boolean working;

    DayType(boolean exempt, boolean absence, boolean working) {
        this.exempt = exempt;
        this.absence = absence;
        this.working = working;
    }

    public boolean isExempt() {
        return exempt;
    }

    public boolean isAbsence() {
        return absence;
    }

    public boolean isWorking() {
        return working;
    }
}
