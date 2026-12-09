package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.model.Structure;
import dev.yooproject.service.ProjectBudgets;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Component;
import java.awt.Dimension;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Create or edit a project: name, description, hour budget, money budget, hourly rate, deadline. */
final class ProjectDialog extends FormDialog<Structure.Project> {

    private static final List<String> CURRENCIES = List.of("EUR", "USD", "CHF", "GBP", "PLN", "CZK", "UAH", "SEK",
            "NOK", "DKK", "HUF", "RON", "TRY", "JPY", "CNY", "CAD", "AUD");

    private final Structure structure;
    private final Structure.Project original;
    private final JTextField name = new JTextField(26);
    private final JTextArea description = new JTextArea(3, 26);
    private final JSpinner hours = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(0.0, 0.0, 1_000_000.0, 1.0)), 8);
    private final JTextField budget = new JTextField(12);
    private final JTextField rate = new JTextField(8);
    private final JComboBox<String> currency = new JComboBox<>(CURRENCIES.toArray(String[]::new));
    private final JTextField deadline = new JTextField(10);
    private final ToggleSwitch archived;

    ProjectDialog(Component parent, Structure structure, Structure.Project project) {
        super(parent, project == null ? I18n.t("structure.newProject") : I18n.t("project.edit"), I18n.t("common.save"));
        this.structure = structure;
        this.original = project;
        var p = project != null ? project : new Structure.Project(Structure.newId(), "");
        name.setText(p.name());
        description.setText(p.description());
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        description.setBorder(new FieldBorder());
        hours.setValue(p.hourBudget().toMinutes() / 60.0);
        budget.setText(p.hasMoneyBudget() ? plain(p.budgetCents()) : "");
        rate.setText(p.isPriced() ? plain(p.rateCents()) : "");
        if (!CURRENCIES.contains(p.currency())) {
            currency.addItem(p.currency());
        }
        currency.setSelectedItem(p.currency());
        currency.setEditable(false);
        deadline.setText(p.deadline() == null ? "" : dateFormat().format(p.deadline()));
        deadline.setToolTipText(I18n.t("project.deadlineHint", dateFormat().format(LocalDate.now().plusMonths(3))));
        archived = new ToggleSwitch(p.archived());
        budget.setPreferredSize(new Dimension(130, budget.getPreferredSize().height));
        rate.setPreferredSize(new Dimension(100, rate.getPreferredSize().height));

        DocumentListener listener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                revalidateInput();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                revalidateInput();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                revalidateInput();
            }
        };
        for (var field : List.of(name, budget, rate, deadline)) {
            field.getDocument().addDocumentListener(listener);
        }
        description.getDocument().addDocumentListener(listener);
        hours.addChangeListener(e -> revalidateInput());
        currency.addActionListener(e -> revalidateInput());
        archived.addItemListener(e -> revalidateInput());

        var hoursUnit = new JLabel(I18n.t("project.hoursUnit"));
        hoursUnit.setForeground(Theme.TEXT_SECONDARY);
        var rateUnit = new JLabel(I18n.t("project.perHour"));
        rateUnit.setForeground(Theme.TEXT_SECONDARY);
        build(new Form()
                .section(I18n.t("project.general"))
                .row(I18n.t("structure.name"), name)
                .row(I18n.t("project.description"), description)
                .section(I18n.t("project.budget"))
                .note(I18n.t("project.budgetHint"))
                .row(I18n.t("project.hourBudget"), hours, hoursUnit)
                .row(I18n.t("project.moneyBudget"), budget, currency)
                .row(I18n.t("project.rate"), rate, rateUnit)
                .row(I18n.t("project.deadline"), deadline)
                .section(I18n.t("project.state"))
                .row(I18n.t("project.archived"), archived)
                .note(I18n.t("project.archivedHint")));
    }

    @Override
    protected Structure.Project collect() {
        var title = name.getText().strip();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("structure.nameRequired");
        }
        if (structure.nameTaken(title, original == null ? "" : original.id())) {
            throw new IllegalArgumentException("project.nameTaken");
        }
        var hourBudget = Duration.ofMinutes(Math.round(((Number) hours.getValue()).doubleValue() * 60));
        long money = ProjectBudgets.parseMoney(budget.getText());
        long perHour = ProjectBudgets.parseMoney(rate.getText());
        LocalDate end = parseDate(deadline.getText());
        var code = (String) currency.getSelectedItem();
        var base = original == null ? new Structure.Project(Structure.newId(), title) : original.renamed(title);
        return base.withBudget(description.getText(), hourBudget, money, perHour, code, end, archived.isSelected());
    }

    @Override
    protected String describe(Structure.Project p) {
        var parts = new StringBuilder();
        if (p.hasMoneyBudget() && p.isPriced()) {
            parts.append(I18n.t("project.buys", Durations.format(p.hoursFromMoney())));
        }
        if (p.hasHourBudget() && p.isPriced()) {
            if (!parts.isEmpty()) {
                parts.append("  ·  ");
            }
            parts.append(I18n.t("project.worth", ProjectBudgets.money(
                    Math.multiplyExact(p.hourBudget().toMinutes(), p.rateCents()) / 60, p.currency(), I18n.locale())));
        }
        if (!p.hasHourBudget() && !p.hasMoneyBudget()) {
            parts.append(I18n.t("project.noLimit"));
        }
        if (original != null && !original.name().equals(p.name())) {
            parts.append("  ·  ").append(I18n.t("project.renameKeeps"));
        }
        return parts.isEmpty() ? " " : parts.toString();
    }

    @Override
    protected void validate(Structure.Project p) {
        if (p.hasMoneyBudget() && !p.isPriced() && !p.hasHourBudget()) {
            throw new IllegalArgumentException("project.rateNeeded");
        }
    }

    private static LocalDate parseDate(String text) {
        var value = text == null ? "" : text.strip();
        if (value.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(value, dateFormat());
        } catch (DateTimeParseException e) {
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException ignored) {
                throw new IllegalArgumentException("project.badDate");
            }
        }
    }

    static DateTimeFormatter dateFormat() {
        return DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT);
    }

    private static String plain(long cents) {
        return cents % 100 == 0 ? Long.toString(cents / 100)
                : java.math.BigDecimal.valueOf(cents).movePointLeft(2).toPlainString().replace('.', ',');
    }
}
