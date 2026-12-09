package dev.yooproject.storage;

import dev.yooproject.model.AuditEvent;
import dev.yooproject.model.ClockState;
import dev.yooproject.model.Contract;
import dev.yooproject.model.MonthStatus;
import dev.yooproject.model.Preferences;
import dev.yooproject.model.WorkDay;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

public record AccountData(Contract contract, Preferences preferences, List<WorkDay> days,
                          Map<YearMonth, MonthStatus> months, List<AuditEvent> audit, ClockState clock) {

    public AccountData {
        days = List.copyOf(days);
        months = Map.copyOf(months);
        audit = List.copyOf(audit);
    }

    public static AccountData fresh() {
        return new AccountData(Contract.standard(), Preferences.defaults(), List.of(), Map.of(), List.of(), null);
    }
}
