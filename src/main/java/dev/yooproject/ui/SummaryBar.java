package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.service.Timesheet;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.GridLayout;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;

final class SummaryBar extends JPanel {

    private final StatTile target = new StatTile(I18n.t("summary.monthTarget"));
    private final StatTile worked = new StatTile(I18n.t("summary.monthWorked"));
    private final StatTile balance = new StatTile(I18n.t("summary.monthBalance"));
    private final StatTile account = new StatTile(I18n.t("summary.account"));
    private final StatTile vacation = new StatTile(I18n.t("summary.vacation"));
    private final StatTile sick = new StatTile(I18n.t("summary.sickDays"));

    SummaryBar() {
        super(new GridLayout(1, 0, 12, 0));
        setOpaque(false);
        add(target);
        add(worked);
        add(balance);
        add(account);
        add(vacation);
        add(sick);
    }

    void update(Timesheet sheet, YearMonth month) {
        var today = sheet.today();
        var first = month.atDay(1);
        var last = month.atEndOfMonth();
        var cutoff = last.isAfter(today) ? today : last;

        var full = sheet.summarize(first, last);
        var soFar = sheet.summarize(first, cutoff);
        var year = sheet.summarize(LocalDate.of(month.getYear(), 1, 1), LocalDate.of(month.getYear(), 12, 31));
        var since = sheet.firstDate().orElse(null);
        var total = sheet.accountBalance(cutoff);

        boolean running = !cutoff.equals(last) && !cutoff.isBefore(first);
        target.show(hours(full.target()), Theme.TEXT, running ? I18n.t("summary.untilToday", hours(soFar.target())) : "");
        worked.show(hours(full.worked()), Theme.TEXT, full.target().isZero() ? ""
                : I18n.t("summary.percent", Math.round(100.0 * full.worked().toSeconds() / full.target().toSeconds())));
        balance.show(Durations.signed(soFar.balance()) + " h", tone(soFar.balance()),
                cutoff.isBefore(first) ? I18n.t("summary.notStarted") : I18n.t("summary.asOf", I18n.shortDate(cutoff)));
        account.show(Durations.signed(total) + " h", tone(total),
                since == null ? I18n.t("summary.noEntries") : I18n.t("summary.since", I18n.shortDate(since)));

        int allowance = sheet.contract().vacationDays();
        int left = allowance - year.vacationDays();
        vacation.show(I18n.t("summary.vacationValue", year.vacationDays(), allowance), Theme.TEXT,
                left >= 0 ? I18n.t("summary.vacationLeft", left) : I18n.t("summary.vacationOver", -left));
        sick.show(Integer.toString(year.sickDays()), Theme.TEXT, I18n.t("summary.inYear", Integer.toString(month.getYear())));
    }

    private static String hours(Duration duration) {
        return Durations.format(duration) + " h";
    }

    private static Color tone(Duration duration) {
        return duration.isNegative() ? Theme.NEGATIVE : duration.isZero() ? Theme.TEXT : Theme.POSITIVE;
    }
}
