package dev.yooproject.model;

public enum DayType {
    WORK(false, false, true),
    HOME_OFFICE(false, false, true),
    BUSINESS_TRIP(false, false, true),
    VACATION(true, true, false),
    SICK(true, true, false),
    FLEX_DAY(false, true, false),
    /** Vacation asked for but not yet approved: still a normal working day for target and balance. */
    VACATION_PENDING(false, true, false);

    /** Types a person can pick by hand; {@link #VACATION_PENDING} only arises from a vacation request. */
    public static java.util.List<DayType> selectable() {
        return java.util.Arrays.stream(values()).filter(t -> t != VACATION_PENDING).toList();
    }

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
