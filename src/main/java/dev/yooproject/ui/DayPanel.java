package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.DayType;
import dev.yooproject.model.Durations;
import dev.yooproject.model.EntrySource;
import dev.yooproject.model.TimeEntry;
import dev.yooproject.model.WorkDay;
import dev.yooproject.service.Timesheet;
import dev.yooproject.service.WorkTimeRules;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class DayPanel extends Card {

    private static final LocalTime DEFAULT_START = LocalTime.of(8, 0);
    private static final Duration LONGEST_PROPOSAL = Duration.ofHours(10);

    private final Timesheet sheet;
    private final Supplier<Duration> limit;
    private final Consumer<RuntimeException> onError;
    private final JLabel heading = new JLabel(" ");
    private final JLabel subheading = new JLabel(" ");
    private final JLabel lock = new JLabel();
    private final JComboBox<DayType> type = new JComboBox<>(DayType.values());
    private final EntryTableModel model = new EntryTableModel();
    private final EntryTable table = new EntryTable(model);
    private final JTextArea note = new JTextArea(3, 20);
    private final JLabel stats = new JLabel(" ");
    private final JLabel issues = new JLabel();
    private final FluentButton addButton = new FluentButton(I18n.t("day.add"), new Glyph(Glyph.Kind.PLUS, 14), FluentButton.Kind.PRIMARY);
    private final FluentButton editButton = new FluentButton(I18n.t("common.edit"), FluentButton.Kind.STANDARD);
    private final FluentButton removeButton = new FluentButton(I18n.t("common.delete"), FluentButton.Kind.STANDARD);
    private LocalDate date;
    private boolean updating;

    DayPanel(Timesheet sheet, Supplier<Duration> limit, Consumer<RuntimeException> onError) {
        super(new BorderLayout(0, 16));
        this.sheet = sheet;
        this.limit = limit;
        this.onError = onError;
        add(createHeader(), BorderLayout.NORTH);
        add(createEntries(), BorderLayout.CENTER);
        add(createFooter(), BorderLayout.SOUTH);
        wire();
    }

    private JComponent createHeader() {
        heading.setFont(Theme.SUBTITLE);
        heading.setForeground(Theme.TEXT);
        subheading.setFont(Theme.CAPTION);
        subheading.setForeground(Theme.TEXT_SECONDARY);
        lock.setFont(Theme.CAPTION_STRONG);
        lock.setForeground(Theme.WARNING);
        lock.setIcon(new Glyph(Glyph.Kind.LOCK, 13, Theme.WARNING));
        lock.setIconTextGap(6);
        lock.setVisible(false);

        var titles = Theme.panel(new GridLayout(0, 1, 0, 2));
        titles.add(heading);
        titles.add(subheading);

        type.setPrototypeDisplayValue(DayType.BUSINESS_TRIP);
        type.setToolTipText(I18n.t("day.type"));
        var typeHolder = Theme.panel(new GridBagLayout());
        typeHolder.add(type);

        var top = Theme.panel(new BorderLayout(12, 0));
        top.add(titles, BorderLayout.CENTER);
        top.add(typeHolder, BorderLayout.EAST);

        var header = Theme.panel(new BorderLayout(0, 8));
        header.add(top, BorderLayout.CENTER);
        header.add(lock, BorderLayout.SOUTH);
        return header;
    }

    private JComponent createEntries() {
        var scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.STROKE));
        scroll.getViewport().setBackground(Theme.SURFACE);

        addButton.addActionListener(e -> addEntry());
        editButton.addActionListener(e -> editEntry());
        removeButton.addActionListener(e -> removeEntries());

        var buttons = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.add(addButton);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(editButton);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(removeButton);

        var panel = Theme.panel(new BorderLayout(0, 12));
        panel.add(scroll, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    private JComponent createFooter() {
        var noteLabel = new JLabel(I18n.t("day.note"));
        noteLabel.setFont(Theme.CAPTION_STRONG);
        noteLabel.setForeground(Theme.TEXT_SECONDARY);

        note.setLineWrap(true);
        note.setWrapStyleWord(true);
        note.setFont(Theme.BODY);
        note.setBorder(new EmptyBorder(6, 8, 6, 8));
        note.setToolTipText(I18n.t("day.noteHint"));
        var noteScroll = new JScrollPane(note);
        noteScroll.setBorder(new FieldBorder());

        stats.setFont(Theme.BODY);
        stats.setForeground(Theme.TEXT_SECONDARY);
        issues.setFont(Theme.CAPTION);
        issues.setForeground(Theme.WARNING);
        issues.setIcon(new Glyph(Glyph.Kind.WARNING, 14, Theme.WARNING));
        issues.setIconTextGap(8);
        issues.setVerticalTextPosition(JLabel.TOP);
        issues.setVisible(false);

        var footer = Theme.panel(null);
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        for (Component c : new Component[]{noteLabel, Box.createVerticalStrut(6), noteScroll,
                Box.createVerticalStrut(14), stats, Box.createVerticalStrut(8), issues}) {
            ((JComponent) c).setAlignmentX(LEFT_ALIGNMENT);
            footer.add(c);
        }
        return footer;
    }

    private void wire() {
        type.addActionListener(e -> {
            if (!updating && date != null) {
                guarded(() -> sheet.put(current().withType((DayType) type.getSelectedItem())));
            }
        });
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.rowAtPoint(e.getPoint()) >= 0) {
                    editEntry();
                }
            }
        });
        bindTable(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "edit-entry", this::editEntry);
        bindTable(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "remove-entries", this::removeEntries);
        note.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                commitNote();
            }
        });
    }

    private void bindTable(KeyStroke key, String name, Runnable action) {
        table.getInputMap(WHEN_FOCUSED).put(key, name);
        table.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(key, name);
        table.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    void show(LocalDate next) {
        if (next.equals(date)) {
            return;
        }
        commitNote();
        date = next;
        table.clearSelection();
        note.setText(current().note());
        note.setCaretPosition(0);
        refresh();
    }

    void refresh() {
        if (date == null) {
            return;
        }
        var day = current();
        boolean editable = sheet.isEditable(date);
        updating = true;
        try {
            heading.setText(I18n.longDate(date));
            subheading.setText(describe(day));
            type.setSelectedItem(day.type());
            type.setEnabled(editable);
            note.setEditable(editable);
            note.setBackground(editable ? Theme.SURFACE : Theme.SURFACE_ALT);
            lock.setVisible(!editable);
            lock.setText(sheet.isReadOnly() ? I18n.t("day.readOnly") : I18n.t("day.locked"));

            int selected = table.getSelectedRow();
            model.setEntries(day.entries());
            if (selected >= 0 && selected < model.getRowCount()) {
                table.setRowSelectionInterval(selected, selected);
            }
            if (!note.isFocusOwner() && !note.getText().strip().equals(day.note())) {
                note.setText(day.note());
            }

            stats.setText(stats(day));
            var problems = WorkTimeRules.check(day, limit.get());
            issues.setVisible(!problems.isEmpty());
            issues.setText(problems.isEmpty() ? "" : "<html>" + String.join("<br>", problems.stream().map(DayPanel::issue).toList()) + "</html>");
        } finally {
            updating = false;
        }
        updateButtons();
    }

    static String issue(WorkTimeRules.Issue issue) {
        return switch (issue.kind()) {
            case OVERLAP -> I18n.t("rule.overlap");
            case SHORT_BREAK -> I18n.t("rule.shortBreak", issue.threshold(), issue.value());
            case OVER_LIMIT -> I18n.t("rule.overLimit", issue.value());
        };
    }

    void commitNote() {
        if (date == null || updating || !sheet.isEditable(date)) {
            return;
        }
        var text = note.getText().strip();
        var day = current();
        if (!text.equals(day.note())) {
            guarded(() -> sheet.put(day.withNote(text)));
        }
    }

    void addEntry() {
        if (date == null || !canAdd()) {
            return;
        }
        new EntryDialog(this, I18n.t("day.add"), proposal(current()), sheet.projects(),
                entry -> sheet.validate(current().plus(entry))).open().ifPresent(entry -> {
            guarded(() -> sheet.put(current().plus(entry)));
            selectEntry(entry);
        });
    }

    private boolean canAdd() {
        return sheet.isEditable(date);
    }

    private void editEntry() {
        if (table.getSelectedRowCount() != 1 || !sheet.isEditable(date)) {
            return;
        }
        int row = table.getSelectedRow();
        var original = model.get(row);
        new EntryDialog(this, I18n.t("day.editEntry"), original, sheet.projects(),
                entry -> sheet.validate(current().replace(row, entry))).open().ifPresent(entry -> {
            if (!entry.equals(original)) {
                guarded(() -> sheet.put(current().replace(row, entry)));
            }
            selectEntry(entry);
        });
    }

    private void removeEntries() {
        var rows = table.getSelectedRows();
        if (rows.length == 0 || !sheet.isEditable(date)) {
            return;
        }
        var day = current();
        var kept = new ArrayList<>(day.entries());
        for (int i = rows.length - 1; i >= 0; i--) {
            kept.remove(rows[i]);
        }
        table.clearSelection();
        guarded(() -> sheet.put(day.withEntries(kept)));
    }

    private void guarded(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException e) {
            refresh();
            onError.accept(e);
        }
    }

    private void selectEntry(TimeEntry entry) {
        int index = current().entries().indexOf(entry);
        if (index >= 0) {
            table.setRowSelectionInterval(index, index);
            table.scrollRectToVisible(table.getCellRect(index, 0, true));
        }
    }

    private TimeEntry proposal(WorkDay day) {
        var projects = sheet.projects();
        if (!day.entries().isEmpty()) {
            var last = day.entries().getLast();
            return new TimeEntry(last.end(), last.end().plusHours(1), Duration.ZERO, last.project(), "", EntrySource.MANUAL);
        }
        var target = sheet.contract().dailyTarget();
        if (target.compareTo(LONGEST_PROPOSAL) > 0) {
            target = LONGEST_PROPOSAL;
        }
        long pause = WorkTimeRules.requiredBreakMinutes(target);
        return new TimeEntry(DEFAULT_START, DEFAULT_START.plus(target).plusMinutes(pause), Duration.ofMinutes(pause),
                projects.isEmpty() ? "" : projects.getFirst(), "", EntrySource.MANUAL);
    }

    private WorkDay current() {
        return sheet.day(date);
    }

    private void updateButtons() {
        boolean editable = date != null && sheet.isEditable(date);
        int count = table.getSelectedRowCount();
        addButton.setEnabled(date != null && canAdd());
        editButton.setEnabled(editable && count == 1);
        removeButton.setEnabled(editable && count > 0);
    }

    private String describe(WorkDay day) {
        var text = new StringBuilder(I18n.t("calendar.week")).append(' ')
                .append(date.get(WeekFields.ISO.weekOfWeekBasedYear()));
        var holiday = sheet.holidays().nameOf(date);
        if (holiday.isPresent()) {
            text.append(" · ").append(holiday.get());
        } else if (!sheet.contract().workDays().contains(date.getDayOfWeek())) {
            text.append(" · ").append(I18n.t("day.free"));
        }
        day.begin().ifPresent(begin -> text.append(" · ").append(begin).append(" – ").append(day.finish().orElseThrow()));
        return text.toString();
    }

    private String stats(WorkDay day) {
        var target = sheet.target(date);
        var worked = day.worked();
        var balance = date.isAfter(sheet.today()) ? Duration.ZERO : worked.minus(target);
        var color = balance.isNegative() ? Theme.NEGATIVE : balance.isZero() ? Theme.TEXT : Theme.POSITIVE;
        var strong = "<b style='color:" + Theme.hex(Theme.TEXT) + "'>";
        return "<html>" + I18n.t("summary.target") + " " + strong + Durations.format(target) + "</b>"
                + "&nbsp;&nbsp;&nbsp;" + I18n.t("summary.worked") + " " + strong + Durations.format(worked) + "</b>"
                + "&nbsp;&nbsp;&nbsp;" + I18n.t("entry.pause") + " " + strong + Durations.format(Duration.ofMinutes(WorkTimeRules.breakMinutes(day))) + "</b>"
                + "&nbsp;&nbsp;&nbsp;" + I18n.t("summary.balance") + " <b style='color:" + Theme.hex(color) + "'>"
                + Durations.signed(balance) + "</b></html>";
    }
}
