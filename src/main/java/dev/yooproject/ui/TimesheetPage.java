package dev.yooproject.ui;

import dev.yooproject.delivery.Delivery;
import dev.yooproject.export.CsvExporter;
import dev.yooproject.i18n.I18n;
import dev.yooproject.model.AuditAction;
import dev.yooproject.model.DayType;
import dev.yooproject.model.Durations;
import dev.yooproject.model.MonthStatus;
import dev.yooproject.model.User;
import dev.yooproject.model.WorkDay;
import dev.yooproject.service.TimeClock;
import dev.yooproject.service.Timesheet;

import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.print.PageFormat;
import java.awt.print.PrinterJob;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

final class TimesheetPage extends Page {

    private static final Logger LOG = Logger.getLogger(TimesheetPage.class.getName());

    private final AppContext context;
    private final User subject;
    private final User viewer;
    private final Timesheet sheet;
    private final TimeClock clock;
    private final Toaster toaster;
    private final Runnable onBack;
    private final CalendarView calendar;
    private final DayPanel dayPanel;
    private final ClockCard clockCard;
    private final SummaryBar summary = new SummaryBar();
    private final JLabel monthTitle = new JLabel(" ");
    private final StatusBadge badge = new StatusBadge();
    private final JLabel selectionInfo = new JLabel();
    private final FluentButton submit = new FluentButton(I18n.t("month.submit"), new Glyph(Glyph.Kind.SEND, 14), FluentButton.Kind.PRIMARY);
    private final FluentButton approve = new FluentButton(I18n.t("month.approve"), new Glyph(Glyph.Kind.CHECK, 14), FluentButton.Kind.PRIMARY);
    private final FluentButton reopen = new FluentButton(I18n.t("month.reopen"), FluentButton.Kind.STANDARD);
    private final FluentButton resend = new FluentButton(I18n.t("month.resend"), new Glyph(Glyph.Kind.SEND, 14), FluentButton.Kind.STANDARD);
    private final Runnable listener = this::refresh;
    private YearMonth shownMonth;
    private WorkDay clipboard;

    TimesheetPage(AppContext context, User subject, User viewer, Timesheet sheet, TimeClock clock, Toaster toaster, Runnable onBack) {
        super(new BorderLayout(0, 16));
        this.context = context;
        this.subject = subject;
        this.viewer = viewer;
        this.sheet = sheet;
        this.clock = clock;
        this.toaster = toaster;
        this.onBack = onBack;
        this.calendar = new CalendarView(sheet, () -> context.org().dailyLimit());
        this.dayPanel = new DayPanel(sheet, () -> context.org().dailyLimit(), this::showError);
        this.clockCard = clock == null ? null : new ClockCard(sheet, clock, () -> context.org().dailyLimit(), this::showError);

        calendar.onSelect(this::selectionChanged);
        calendar.onActivate(date -> dayPanel.addEntry());
        calendar.popupMenu(this::contextMenu);
        calendar.bind(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), () -> clear(calendar.selection()));
        sheet.addListener(listener);

        add(createToolbar(), BorderLayout.NORTH);
        add(createBody(), BorderLayout.CENTER);
        add(summary, BorderLayout.SOUTH);
        calendar.select(sheet.today(), false);
    }

    @Override
    void tick() {
        if (clockCard != null) {
            clockCard.refresh();
        }
    }

    @Override
    void dispose() {
        sheet.removeListener(listener);
        dayPanel.commitNote();
    }

    @Override
    void focusDefault() {
        calendar.requestFocusInWindow();
    }

    Timesheet sheet() {
        return sheet;
    }

    YearMonth month() {
        return shownMonth;
    }

    void addEntry() {
        dayPanel.addEntry();
    }

    void commit() {
        dayPanel.commitNote();
    }

    void goToday() {
        calendar.select(sheet.today(), false);
    }

    void step(int months) {
        calendar.select(calendar.lead().plusMonths(months), false);
    }

    void copyDay() {
        clipboard = sheet.day(calendar.lead());
        toaster.show(Dialogs.Tone.INFO, I18n.t("calendar.copied"), I18n.longDate(calendar.lead()));
    }

    void pasteDay() {
        paste(calendar.selection());
    }

    void undo() {
        guarded(() -> sheet.undo().ifPresent(this::reveal));
    }

    void redo() {
        guarded(() -> sheet.redo().ifPresent(this::reveal));
    }

    private JComponent createToolbar() {
        var today = new FluentButton(I18n.t("calendar.today"), FluentButton.Kind.STANDARD);
        today.addActionListener(e -> goToday());
        var previous = FluentButton.icon(new Chevron(Chevron.Direction.LEFT), I18n.t("calendar.previous"));
        previous.addActionListener(e -> step(-1));
        var next = FluentButton.icon(new Chevron(Chevron.Direction.RIGHT), I18n.t("calendar.next"));
        next.addActionListener(e -> step(1));
        monthTitle.setFont(Theme.TITLE);
        monthTitle.setForeground(Theme.TEXT);

        var left = Box.createHorizontalBox();
        if (onBack != null) {
            var back = new FluentButton(I18n.t("team.back"), new Chevron(Chevron.Direction.LEFT), FluentButton.Kind.SUBTLE);
            back.addActionListener(e -> onBack.run());
            left.add(back);
            left.add(Box.createHorizontalStrut(6));
            var who = new JLabel(subject.displayName(), Avatar.of(subject.initials(), subject.id(), 28), SwingConstants.LEADING);
            who.setFont(Theme.BODY_STRONG);
            who.setIconTextGap(8);
            left.add(who);
            left.add(Box.createHorizontalStrut(18));
        }
        left.add(today);
        left.add(Box.createHorizontalStrut(10));
        left.add(previous);
        left.add(next);
        left.add(Box.createHorizontalStrut(14));
        left.add(monthTitle);
        left.add(Box.createHorizontalStrut(12));
        left.add(badge);

        submit.addActionListener(e -> submitMonth());
        approve.addActionListener(e -> changeStatus(MonthStatus.APPROVED));
        reopen.addActionListener(e -> changeStatus(MonthStatus.OPEN));
        resend.addActionListener(e -> sendReport(shownMonth, false));
        var more = new FluentButton(I18n.t("export.title"), new Glyph(Glyph.Kind.EXPORT, 14), FluentButton.Kind.STANDARD);
        more.addActionListener(e -> exportMenu().show(more, 0, more.getHeight() + 4));

        var right = Box.createHorizontalBox();
        for (var button : List.of(reopen, resend, approve, submit)) {
            right.add(button);
            right.add(Box.createHorizontalStrut(8));
        }
        right.add(more);

        var bar = Theme.panel(new BorderLayout());
        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JComponent createBody() {
        var calendarCard = new Card(new BorderLayout(0, 12));
        calendarCard.setBorder(new EmptyBorder(12, 12, 14, 16));
        calendarCard.add(calendar, BorderLayout.CENTER);
        calendarCard.add(createLegend(), BorderLayout.SOUTH);

        var side = Theme.panel(new BorderLayout(0, 16));
        if (clockCard != null) {
            side.add(clockCard, BorderLayout.NORTH);
        }
        side.add(dayPanel, BorderLayout.CENTER);
        side.setPreferredSize(new Dimension(450, 0));

        var body = Theme.panel(new BorderLayout(16, 0));
        body.add(calendarCard, BorderLayout.CENTER);
        body.add(side, BorderLayout.EAST);
        return body;
    }

    private JComponent createLegend() {
        var legend = Box.createHorizontalBox();
        legend.add(Box.createHorizontalStrut(6));
        for (var type : DayType.values()) {
            legend.add(legendItem(I18n.label(type), Theme.color(type)));
            legend.add(Box.createHorizontalStrut(14));
        }
        legend.add(legendItem(I18n.t("calendar.holiday"), Theme.HOLIDAY_TEXT));
        legend.add(Box.createHorizontalGlue());
        selectionInfo.setFont(Theme.CAPTION);
        selectionInfo.setForeground(Theme.TEXT_SECONDARY);
        legend.add(selectionInfo);
        return legend;
    }

    private static JLabel legendItem(String text, Color color) {
        var label = new JLabel(text, new Dot(color, 8), SwingConstants.LEADING);
        label.setIconTextGap(6);
        label.setFont(Theme.CAPTION);
        label.setForeground(Theme.TEXT_SECONDARY);
        return label;
    }

    private void selectionChanged(LocalDate lead) {
        dayPanel.show(lead);
        var month = YearMonth.from(lead);
        if (!month.equals(shownMonth)) {
            shownMonth = month;
            monthTitle.setText(I18n.monthYear(month));
            summary.update(sheet, month);
            updateMonthActions();
        }
        updateSelectionInfo();
    }

    private void refresh() {
        calendar.repaint();
        dayPanel.refresh();
        summary.update(sheet, shownMonth);
        updateSelectionInfo();
        updateMonthActions();
        if (clockCard != null) {
            clockCard.refresh();
        }
    }

    private void updateMonthActions() {
        if (shownMonth == null) {
            return;
        }
        var status = sheet.status(shownMonth);
        badge.set(status);
        boolean own = !sheet.isReadOnly();
        boolean current = !shownMonth.isAfter(YearMonth.from(sheet.today()));
        boolean delivery = context.org().delivery().mode() != dev.yooproject.model.DeliverySettings.Mode.NONE;
        submit.setVisible(own && status == MonthStatus.OPEN && current);
        resend.setVisible(own && status != MonthStatus.OPEN && delivery);
        approve.setVisible(viewer.isAdmin() && status == MonthStatus.SUBMITTED);
        reopen.setVisible(viewer.isAdmin() && status != MonthStatus.OPEN);
    }

    private void updateSelectionInfo() {
        var dates = calendar.selection();
        if (dates.size() < 2) {
            selectionInfo.setText("");
            return;
        }
        long seconds = 0;
        for (var date : dates) {
            seconds += sheet.day(date).worked().toSeconds();
        }
        selectionInfo.setText(I18n.t("calendar.selection", dates.size(), Durations.format(Duration.ofSeconds(seconds))));
    }

    private void reveal(LocalDate date) {
        if (!calendar.selection().contains(date)) {
            calendar.select(date, false);
        }
    }

    private JPopupMenu contextMenu(List<LocalDate> dates) {
        var menu = new JPopupMenu();
        boolean single = dates.size() == 1;
        boolean editable = dates.stream().allMatch(sheet::isEditable);
        if (single) {
            var add = menuItem(I18n.t("day.add"), dayPanel::addEntry);
            add.setEnabled(editable);
            menu.add(add);
            menu.addSeparator();
        }
        var types = new JMenu(single ? I18n.t("day.type") : I18n.t("calendar.typeFor", dates.size()));
        types.setEnabled(editable);
        for (var type : DayType.selectable()) {
            types.add(menuItem(I18n.label(type), () -> applyType(dates, type)));
        }
        menu.add(types);
        menu.addSeparator();
        var copy = menuItem(I18n.t("common.copy"), () -> {
            clipboard = sheet.day(dates.getFirst());
            toaster.show(Dialogs.Tone.INFO, I18n.t("calendar.copied"), I18n.longDate(dates.getFirst()));
        });
        copy.setEnabled(single);
        menu.add(copy);
        var paste = menuItem(I18n.t("common.paste"), () -> paste(dates));
        paste.setEnabled(clipboard != null && editable);
        menu.add(paste);
        menu.addSeparator();
        var clear = menuItem(single ? I18n.t("calendar.clearDay") : I18n.t("calendar.clearDays", dates.size()), () -> clear(dates));
        clear.setEnabled(editable);
        menu.add(clear);
        return menu;
    }

    private static JMenuItem menuItem(String text, Runnable action) {
        var item = new JMenuItem(text);
        item.addActionListener(e -> action.run());
        return item;
    }

    private void applyType(List<LocalDate> dates, DayType type) {
        boolean skipFree = dates.size() > 1 && type.isAbsence();
        var changed = dates.stream()
                .filter(date -> !skipFree || sheet.isWorkingDay(date))
                .map(date -> sheet.day(date).withType(type))
                .toList();
        long requested = changed.stream().filter(d -> sheet.day(d.date()).type() != DayType.VACATION).count();
        guarded(() -> sheet.putAll(changed));
        if (type == DayType.VACATION && sheet.vacationNeedsApproval() && requested > 0) {
            toaster.show(Dialogs.Tone.INFO, I18n.t("leave.sentTitle"), I18n.t("leave.sentText", requested));
        }
    }

    private void paste(List<LocalDate> dates) {
        if (clipboard == null) {
            return;
        }
        var source = clipboard;
        boolean skipFree = dates.size() > 1;
        var changed = dates.stream()
                .filter(date -> !skipFree || sheet.isWorkingDay(date))
                .map(date -> new WorkDay(date, source.type(),
                        source.entries().stream().map(dev.yooproject.model.TimeEntry::asManual).toList(), source.note()))
                .toList();
        guarded(() -> sheet.putAll(changed));
    }

    private void clear(List<LocalDate> dates) {
        guarded(() -> sheet.putAll(dates.stream().map(WorkDay::empty).toList()));
    }

    private void guarded(Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException e) {
            showError(e);
        }
    }

    private void showError(RuntimeException e) {
        Dialogs.message(this, Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
    }

    private JPopupMenu exportMenu() {
        var menu = new JPopupMenu();
        menu.add(menuItem(I18n.t("export.csv"), this::exportCsv));
        menu.add(menuItem(I18n.t("export.signed"), this::exportSigned));
        menu.addSeparator();
        menu.add(menuItem(I18n.t("export.print"), this::print));
        return menu;
    }

    void exportCsv() {
        commit();
        var file = chooseFile(I18n.t("export.csv"), "Stundenzettel_" + shownMonth + ".csv");
        if (file == null) {
            return;
        }
        try {
            new CsvExporter(sheet).export(shownMonth, file);
            toaster.show(Dialogs.Tone.SUCCESS, I18n.t("export.done"), file.toString());
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("export.failed"), e.getMessage());
        }
    }

    private void exportSigned() {
        commit();
        var report = context.reports().build(subject, sheet, shownMonth, context.org());
        var file = chooseFile(I18n.t("export.signed"), report.fileName() + ".json");
        if (file == null) {
            return;
        }
        try {
            Files.writeString(file, report.json(), StandardCharsets.UTF_8);
            toaster.show(Dialogs.Tone.SUCCESS, I18n.t("export.done"), file.toString());
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("export.failed"), e.getMessage());
        }
    }

    void print() {
        commit();
        var job = PrinterJob.getPrinterJob();
        job.setJobName(I18n.t("app.name") + " " + I18n.monthYear(shownMonth));
        var format = job.defaultPage();
        format.setOrientation(PageFormat.PORTRAIT);
        job.setPrintable(new MonthReport(sheet, shownMonth, subject.displayName(), context.org().company()), format);
        if (!job.printDialog()) {
            return;
        }
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                job.print();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    toaster.show(Dialogs.Tone.SUCCESS, I18n.t("export.printed"), null);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    toaster.show(Dialogs.Tone.ERROR, I18n.t("export.failed"), Dialogs.error(e.getCause()));
                }
            }
        }.execute();
    }

    private Path chooseFile(String title, String suggested) {
        var dialog = new FileDialog((Frame) javax.swing.SwingUtilities.getWindowAncestor(this), title, FileDialog.SAVE);
        dialog.setFile(suggested);
        dialog.setVisible(true);
        if (dialog.getFile() == null) {
            return null;
        }
        return Path.of(dialog.getDirectory(), dialog.getFile());
    }

    void submitMonth() {
        commit();
        var month = shownMonth;
        var totals = sheet.summarize(month.atDay(1), month.atEndOfMonth());
        if (clock != null && clock.status() != TimeClock.Status.OFF && YearMonth.from(sheet.today()).equals(month)) {
            toaster.show(Dialogs.Tone.WARNING, I18n.t("month.submit"), I18n.t("month.clockRunning"));
            return;
        }
        var text = I18n.t("month.submitConfirm", I18n.monthYear(month), Durations.format(totals.worked()),
                Durations.signed(totals.balance()));
        if (!Dialogs.confirm(this, I18n.t("month.submit"), text, I18n.t("month.submit"), false)) {
            return;
        }
        guarded(() -> {
            sheet.submit(month);
            sendReport(month, true);
        });
    }

    private void changeStatus(MonthStatus status) {
        var month = shownMonth;
        if (status == MonthStatus.OPEN && !Dialogs.confirm(this, I18n.t("month.reopen"),
                I18n.t("month.reopenConfirm", I18n.monthYear(month), subject.displayName()), I18n.t("month.reopen"), true)) {
            return;
        }
        if (status == MonthStatus.APPROVED) {
            sheet.approve(month);
        } else {
            sheet.reopen(month);
        }
        toaster.show(Dialogs.Tone.SUCCESS, I18n.label(status), I18n.monthYear(month) + " · " + subject.displayName());
    }

    private void sendReport(YearMonth month, boolean afterSubmit) {
        var org = context.org();
        var sender = Delivery.sender(org.delivery());
        if (sender.isEmpty()) {
            if (afterSubmit) {
                toaster.show(Dialogs.Tone.SUCCESS, I18n.t("month.submitted"), I18n.t("month.noDelivery"));
            }
            return;
        }
        var report = context.reports().build(subject, sheet, month, org);
        resend.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                sender.get().send(report);
                return null;
            }

            @Override
            protected void done() {
                resend.setEnabled(true);
                try {
                    get();
                    sheet.log(AuditAction.REPORT_SENT, month.atDay(1), org.delivery().mode().name());
                    toaster.show(Dialogs.Tone.SUCCESS, I18n.t("month.sent"), I18n.monthYear(month));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    LOG.log(Level.WARNING, "Report delivery failed", e.getCause());
                    toaster.show(Dialogs.Tone.ERROR, I18n.t("month.sendFailed"), Dialogs.error(e.getCause()));
                }
            }
        }.execute();
    }

    private static final class StatusBadge extends JComponent {
        private MonthStatus status = MonthStatus.OPEN;

        StatusBadge() {
            setOpaque(false);
            setFont(Theme.CAPTION_STRONG);
        }

        void set(MonthStatus next) {
            status = next;
            setToolTipText(I18n.t("month.status.hint." + next.name()));
            revalidate();
            repaint();
        }

        private Color color() {
            return switch (status) {
                case OPEN -> Theme.TEXT_SECONDARY;
                case SUBMITTED -> Theme.WARNING;
                case APPROVED -> Theme.POSITIVE;
            };
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(getFont()).stringWidth(I18n.label(status)) + (status.isLocked() ? 40 : 22), 24);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                var color = color();
                g.setColor(Theme.mix(color, Color.WHITE, 0.88));
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), getHeight(), getHeight()));
                int x = 11;
                if (status.isLocked()) {
                    new Glyph(Glyph.Kind.LOCK, 12, color).paintIcon(this, g, 10, (getHeight() - 12) / 2);
                    x = 28;
                }
                g.setColor(color);
                g.setFont(getFont());
                var fm = g.getFontMetrics();
                g.drawString(I18n.label(status), x, (getHeight() - fm.getHeight()) / 2f + fm.getAscent());
            } finally {
                g.dispose();
            }
        }
    }
}
