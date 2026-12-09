package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.model.EntrySource;
import dev.yooproject.model.TimeEntry;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.ChangeListener;
import java.awt.Component;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

final class EntryDialog extends FormDialog<TimeEntry> {

    private final TimeEntry initial;
    private final Consumer<TimeEntry> check;
    private final JSpinner start;
    private final JSpinner end;
    private final JSpinner pause = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(0, 0, 720, 5)), 3);
    private final JComboBox<String> project;
    private final JTextField activity = new JTextField(26);

    EntryDialog(Component parent, String title, TimeEntry initial, List<String> projects, Consumer<TimeEntry> check) {
        super(parent, title, I18n.t("common.save"));
        this.initial = initial;
        this.check = check;
        start = Spinners.time(initial.start());
        end = Spinners.time(initial.end());
        pause.setValue((int) initial.pause().toMinutes());
        var choices = new ArrayList<String>();
        choices.add("");
        choices.addAll(projects);
        if (!initial.project().isEmpty() && !choices.contains(initial.project())) {
            choices.add(initial.project());
        }
        project = new JComboBox<>(choices.toArray(String[]::new));
        project.setSelectedItem(initial.project());
        activity.setText(initial.activity());

        ChangeListener onChange = e -> revalidateInput();
        start.addChangeListener(onChange);
        end.addChangeListener(onChange);
        pause.addChangeListener(onChange);

        build(new Form()
                .row(I18n.t("entry.period"), start, new JLabel(I18n.t("entry.until")), end)
                .row(I18n.t("entry.pause"), pause, new JLabel(I18n.t("entry.minutes")))
                .row(I18n.t("entry.project"), project)
                .row(I18n.t("entry.activity"), activity));
    }

    @Override
    protected TimeEntry collect() {
        var entry = new TimeEntry(
                Spinners.time(start),
                Spinners.time(end),
                Duration.ofMinutes(((Number) pause.getValue()).longValue()),
                Objects.toString(project.getSelectedItem(), ""),
                activity.getText(),
                EntrySource.MANUAL);
        var unchanged = new TimeEntry(initial.start(), initial.end(), initial.pause(), initial.project(), initial.activity(),
                EntrySource.MANUAL);
        return entry.equals(unchanged) ? initial : entry;
    }

    @Override
    protected void validate(TimeEntry entry) {
        check.accept(entry);
    }

    @Override
    protected String describe(TimeEntry entry) {
        return I18n.t("entry.netTime", Durations.format(entry.net())) + (entry.overnight() ? " · " + I18n.t("entry.overnight") : "");
    }
}
