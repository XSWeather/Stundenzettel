package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Contract;
import dev.yooproject.model.Durations;
import dev.yooproject.model.FederalState;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.Component;
import java.time.DayOfWeek;
import java.time.Duration;
import java.util.EnumSet;

final class ContractDialog extends FormDialog<Contract> {

    private final JSpinner weekly = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(40.0, 1.0, 80.0, 0.5)), 4);
    private final JCheckBox[] days = new JCheckBox[7];
    private final JComboBox<FederalState> state = new JComboBox<>(FederalState.values());
    private final JSpinner vacation = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(30, 0, 365, 1)), 3);

    ContractDialog(Component parent, String employee, Contract current) {
        super(parent, I18n.t("contract.title", employee), I18n.t("common.save"));
        weekly.setValue(current.weeklyTarget().toMinutes() / 60.0);
        state.setSelectedItem(current.state());
        state.setMaximumRowCount(16);
        vacation.setValue(current.vacationDays());
        for (int i = 0; i < days.length; i++) {
            var day = DayOfWeek.of(i + 1);
            days[i] = new JCheckBox(I18n.weekdayShort(day), current.workDays().contains(day));
            days[i].setOpaque(false);
            days[i].addActionListener(e -> revalidateInput());
        }
        weekly.addChangeListener(e -> revalidateInput());
        build(new Form()
                .row(I18n.t("contract.weekly"), weekly, new JLabel(I18n.t("contract.hours")))
                .row(I18n.t("contract.days"), days)
                .row(I18n.t("contract.state"), state)
                .row(I18n.t("contract.vacation"), vacation, new JLabel(I18n.t("contract.perYear")))
                .note(I18n.t("contract.note")));
    }

    @Override
    protected Contract collect() {
        var workDays = EnumSet.noneOf(DayOfWeek.class);
        for (int i = 0; i < days.length; i++) {
            if (days[i].isSelected()) {
                workDays.add(DayOfWeek.of(i + 1));
            }
        }
        return new Contract(Duration.ofMinutes(Math.round(((Number) weekly.getValue()).doubleValue() * 60)), workDays,
                ((Number) vacation.getValue()).intValue(), (FederalState) state.getSelectedItem());
    }

    @Override
    protected String describe(Contract contract) {
        return I18n.t("contract.daily", Durations.format(contract.dailyTarget()));
    }
}
