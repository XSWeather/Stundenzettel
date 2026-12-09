package dev.yooproject.ui;

import dev.yooproject.export.CsvExporter;
import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.model.Structure;
import dev.yooproject.model.Text;
import dev.yooproject.model.User;
import dev.yooproject.service.ProjectBudgets;
import dev.yooproject.service.ProjectBudgets.Level;
import dev.yooproject.service.ProjectBudgets.Usage;
import dev.yooproject.service.Timesheet;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FileDialog;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Projects and budgets: how many hours and how much money each project may use, how much is used,
 * who booked it, how fast, and when it will run out. Administrators see money and can edit;
 * employees see the hour budgets of their own projects.
 */
final class ProjectsPage extends Page {

    private enum Filter { ACTIVE, ATTENTION, ALL, ARCHIVED }

    private final AppContext context;
    private final User user;
    private final Timesheet sheet;
    private final Toaster toaster;
    private final boolean admin;
    private final JLabel subtitle = new JLabel(" ");
    private final ProgressRing ring = new ProgressRing(20);
    private final StatTile hoursTile = new StatTile(I18n.t("budget.tile.hours"));
    private final StatTile costTile = new StatTile(I18n.t("budget.tile.cost"));
    private final StatTile budgetTile = new StatTile(I18n.t("budget.tile.budget"));
    private final StatTile attentionTile = new StatTile(I18n.t("budget.tile.attention"));
    private final HintField search = new HintField(I18n.t("budget.search"), 18);
    private final JComboBox<String> filter = new JComboBox<>();
    private final DefaultListModel<Usage> model = new DefaultListModel<>();
    private final JList<Usage> list = new JList<>(model);
    private final Detail detail = new Detail();
    private final FluentButton edit = new FluentButton(I18n.t("project.edit"), new Glyph(Glyph.Kind.PENCIL, 14), FluentButton.Kind.STANDARD);
    private final FluentButton archive = new FluentButton(I18n.t("project.archive"), new Glyph(Glyph.Kind.ARCHIVE, 14), FluentButton.Kind.STANDARD);
    private Map<String, String> names = Map.of();
    private ProjectBudgets.Report report;
    private String selectedId;
    private boolean loading;

    ProjectsPage(AppContext context, User user, Timesheet sheet, Toaster toaster) {
        super(new BorderLayout(0, 16));
        this.context = context;
        this.user = user;
        this.sheet = sheet;
        this.toaster = toaster;
        this.admin = user.isAdmin();

        var title = new JLabel(I18n.t(admin ? "budget.title" : "budget.titleOwn"));
        title.setFont(Theme.TITLE);
        subtitle.setFont(Theme.BODY);
        subtitle.setForeground(Theme.TEXT_SECONDARY);
        var titles = Theme.panel(new BorderLayout(0, 4));
        titles.add(title, BorderLayout.NORTH);
        titles.add(subtitle, BorderLayout.SOUTH);

        var refresh = new FluentButton(I18n.t("common.refresh"), FluentButton.Kind.SUBTLE);
        refresh.addActionListener(e -> reload());
        var actions = Box.createHorizontalBox();
        actions.add(ring);
        actions.add(Box.createHorizontalStrut(10));
        actions.add(refresh);
        if (admin) {
            var export = new FluentButton(I18n.t("budget.export"), new Glyph(Glyph.Kind.EXPORT, 14), FluentButton.Kind.STANDARD);
            export.addActionListener(e -> exportCsv());
            var create = new FluentButton(I18n.t("structure.newProject"), new Glyph(Glyph.Kind.PLUS, 14), FluentButton.Kind.PRIMARY);
            create.addActionListener(e -> createProject());
            actions.add(Box.createHorizontalStrut(8));
            actions.add(export);
            actions.add(Box.createHorizontalStrut(8));
            actions.add(create);
        }
        var header = Theme.panel(new BorderLayout());
        header.add(titles, BorderLayout.WEST);
        header.add(actions, BorderLayout.EAST);

        var tiles = Theme.panel(new GridLayout(1, admin ? 4 : 2, 12, 0));
        tiles.add(hoursTile);
        if (admin) {
            tiles.add(costTile);
            tiles.add(budgetTile);
        }
        tiles.add(attentionTile);

        var north = Theme.panel(new BorderLayout(0, 16));
        north.add(header, BorderLayout.NORTH);
        north.add(tiles, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        for (var f : Filter.values()) {
            filter.addItem(I18n.t("budget.filter." + f.name()));
        }
        filter.addActionListener(e -> applyFilter());
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyFilter();
            }
        });
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new Renderer());
        list.setFixedCellHeight(84);
        list.setOpaque(false);
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                var value = list.getSelectedValue();
                if (value != null) {
                    selectedId = value.project().id();
                }
                detail.show(value);
                updateButtons();
            }
        });
        list.getAccessibleContext().setAccessibleName(I18n.t("budget.title"));

        var tools = Theme.panel(new BorderLayout(8, 0));
        tools.add(search, BorderLayout.CENTER);
        tools.add(filter, BorderLayout.EAST);
        var listScroll = new JScrollPane(list);
        listScroll.setBorder(BorderFactory.createEmptyBorder());
        listScroll.getVerticalScrollBar().setUnitIncrement(28);
        var listCard = new Card(new BorderLayout(0, 12));
        listCard.add(tools, BorderLayout.NORTH);
        listCard.add(listScroll, BorderLayout.CENTER);

        edit.addActionListener(e -> editSelected());
        archive.addActionListener(e -> toggleArchive());
        var detailCard = new Card(new BorderLayout(0, 12));
        var detailScroll = new JScrollPane(detail);
        detailScroll.setBorder(BorderFactory.createEmptyBorder());
        detailScroll.getVerticalScrollBar().setUnitIncrement(20);
        detailCard.add(detailScroll, BorderLayout.CENTER);
        if (admin) {
            var buttons = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            buttons.add(edit);
            buttons.add(Box.createHorizontalStrut(8));
            buttons.add(archive);
            detailCard.add(buttons, BorderLayout.SOUTH);
        }

        var body = Theme.panel(new GridLayout(1, 2, 16, 0));
        body.add(listCard);
        body.add(detailCard);
        add(body, BorderLayout.CENTER);
        detail.show(null);
        updateButtons();
    }

    @Override
    void activated() {
        reload();
    }

    @Override
    void focusDefault() {
        search.requestFocusInWindow();
    }

    /** Latest report, or null before the first load; used by the main window for the menu badge. */
    ProjectBudgets.Report report() {
        return report;
    }

    void reload() {
        if (loading) {
            return;
        }
        loading = true;
        ring.spin(true);
        var live = sheet.snapshot();
        new SwingWorker<ProjectBudgets.Report, Void>() {
            @Override
            protected ProjectBudgets.Report doInBackground() {
                return context.budgetReport(user, live);
            }

            @Override
            protected void done() {
                loading = false;
                ring.spin(false);
                try {
                    report = get();
                    var map = new HashMap<String, String>();
                    context.auth().users().forEach(u -> map.put(u.id(), u.displayName()));
                    names = map;
                    render();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    toaster.show(Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e.getCause()));
                }
            }
        }.execute();
    }

    private List<Usage> visible() {
        if (report == null) {
            return List.of();
        }
        var own = admin ? null : context.structure().projectsFor(user.id()).stream().map(Structure.Project::id).toList();
        return ProjectBudgets.byUrgency(report.projects()).stream()
                .filter(u -> own == null || own.contains(u.project().id()))
                .toList();
    }

    private void render() {
        var all = visible();
        long totalMinutes = all.stream().filter(u -> !u.project().archived()).mapToLong(u -> u.total().toMinutes()).sum();
        long cost = all.stream().filter(u -> !u.project().archived()).mapToLong(Usage::costCents).sum();
        long budget = all.stream().filter(u -> !u.project().archived()).mapToLong(u -> u.project().budgetCents()).sum();
        long exceeded = all.stream().filter(u -> !u.project().archived() && u.level() == Level.EXCEEDED).count();
        long warning = all.stream().filter(u -> !u.project().archived() && u.level() == Level.WARNING).count();
        long active = all.stream().filter(u -> !u.project().archived()).count();
        var currency = mainCurrency(all);

        hoursTile.show(Durations.format(Duration.ofMinutes(totalMinutes)) + " h", Theme.TEXT,
                I18n.t("budget.tile.hoursHint", active));
        if (admin) {
            costTile.show(ProjectBudgets.money(cost, currency, I18n.locale()), Theme.TEXT, I18n.t("budget.tile.costHint"));
            budgetTile.show(budget == 0 ? "–" : ProjectBudgets.money(budget, currency, I18n.locale()), Theme.TEXT,
                    budget == 0 ? I18n.t("budget.tile.noBudget")
                            : budget - cost < 0 ? I18n.t("budget.tile.over", ProjectBudgets.money(cost - budget, currency, I18n.locale()))
                            : I18n.t("budget.tile.left", ProjectBudgets.money(budget - cost, currency, I18n.locale())));
        }
        attentionTile.show(Long.toString(exceeded + warning), exceeded > 0 ? Theme.NEGATIVE : warning > 0 ? Theme.WARNING : Theme.POSITIVE,
                I18n.t("budget.tile.attentionHint", exceeded, warning));

        var extra = new StringBuilder(I18n.t("budget.subtitle", active, exceeded, warning));
        if (admin && report != null && !report.unassigned().isZero()) {
            extra.append("  ·  ").append(I18n.t("budget.unassigned", Durations.format(report.unassigned())));
        }
        if (report != null && !report.unreadable().isEmpty()) {
            extra.append("  ·  ").append(I18n.t("budget.unreadable", report.unreadable().size()));
        }
        subtitle.setText(extra.toString());
        applyFilter();
    }

    private void applyFilter() {
        var query = search.getText().strip().toLowerCase(Locale.ROOT);
        var mode = Filter.values()[Math.max(0, filter.getSelectedIndex())];
        var keep = selectedId;
        model.clear();
        for (var usage : visible()) {
            var p = usage.project();
            boolean pass = switch (mode) {
                case ACTIVE -> !p.archived();
                case ATTENTION -> !p.archived() && (usage.level() == Level.WARNING || usage.level() == Level.EXCEEDED);
                case ALL -> true;
                case ARCHIVED -> p.archived();
            };
            if (pass && (query.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(query)
                    || p.description().toLowerCase(Locale.ROOT).contains(query))) {
                model.addElement(usage);
            }
        }
        int index = 0;
        for (int i = 0; i < model.size(); i++) {
            if (model.get(i).project().id().equals(keep)) {
                index = i;
            }
        }
        if (!model.isEmpty()) {
            list.setSelectedIndex(index);
            list.ensureIndexIsVisible(index);
        } else {
            detail.show(null);
        }
        updateButtons();
    }

    private void updateButtons() {
        var usage = list.getSelectedValue();
        edit.setEnabled(usage != null);
        archive.setEnabled(usage != null);
        archive.setText(usage != null && usage.project().archived() ? I18n.t("project.restore") : I18n.t("project.archive"));
    }

    private void createProject() {
        new ProjectDialog(this, context.structure(), null).open().ifPresent(project -> {
            selectedId = project.id();
            save(s -> s.withProject(project), I18n.t("project.created", project.name()));
        });
    }

    private void editSelected() {
        var usage = list.getSelectedValue();
        if (usage == null) {
            return;
        }
        var current = context.structure().project(usage.project().id()).orElse(null);
        if (current == null) {
            reload();
            return;
        }
        new ProjectDialog(this, context.structure(), current).open()
                .ifPresent(project -> save(s -> s.withProject(project), I18n.t("project.saved", project.name())));
    }

    private void toggleArchive() {
        var usage = list.getSelectedValue();
        if (usage == null) {
            return;
        }
        var p = context.structure().project(usage.project().id()).orElse(null);
        if (p == null) {
            return;
        }
        var next = p.withBudget(p.description(), p.hourBudget(), p.budgetCents(), p.rateCents(), p.currency(),
                p.deadline(), !p.archived());
        save(s -> s.withProject(next), I18n.t(next.archived() ? "project.archivedToast" : "project.restoredToast", p.name()));
    }

    private void save(java.util.function.UnaryOperator<Structure> change, String message) {
        try {
            context.updateStructure(change.apply(context.structure()));
            toaster.show(Dialogs.Tone.SUCCESS, I18n.t("project.savedTitle"), message);
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
        }
        reload();
    }

    private void exportCsv() {
        if (report == null) {
            return;
        }
        var dialog = new FileDialog((Frame) javax.swing.SwingUtilities.getWindowAncestor(this), I18n.t("budget.export"), FileDialog.SAVE);
        dialog.setFile("Projektbudgets-" + LocalDate.now(context.clock()) + ".csv");
        dialog.setVisible(true);
        if (dialog.getFile() == null) {
            return;
        }
        var file = Path.of(dialog.getDirectory(), dialog.getFile());
        var out = new StringBuilder(4096).append('﻿');
        CsvExporter.row(out, I18n.t("structure.name"), I18n.t("budget.col.spent"), I18n.t("project.hourBudget"),
                I18n.t("budget.col.hourShare"), I18n.t("project.rate"), I18n.t("budget.col.cost"), I18n.t("project.moneyBudget"),
                I18n.t("budget.col.moneyShare"), I18n.t("project.currency"), I18n.t("project.deadline"), I18n.t("budget.col.runsOut"),
                I18n.t("project.state"));
        var today = LocalDate.now(context.clock());
        for (var u : ProjectBudgets.byUrgency(report.projects())) {
            var p = u.project();
            CsvExporter.row(out, p.name(), Durations.decimal(u.total()), p.hasHourBudget() ? Durations.decimal(p.hourBudget()) : "",
                    percent(u.hourRatio()), p.isPriced() ? plainMoney(p.rateCents()) : "", plainMoney(u.costCents()),
                    p.hasMoneyBudget() ? plainMoney(p.budgetCents()) : "", percent(u.moneyRatio()), p.currency(),
                    p.deadline() == null ? "" : ProjectDialog.dateFormat().format(p.deadline()),
                    u.runsOutOn(today).map(d -> ProjectDialog.dateFormat().format(d)).orElse(""),
                    p.archived() ? I18n.t("project.archived") : I18n.t("budget.level." + u.level().name()));
        }
        try {
            Files.writeString(file, out.toString(), StandardCharsets.UTF_8);
            toaster.show(Dialogs.Tone.SUCCESS, I18n.t("budget.export"), file.getFileName().toString());
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
        }
    }

    private static String hoursLeft(Duration left) {
        return left.isNegative() ? I18n.t("budget.hoursOver", Durations.format(left.negated()))
                : I18n.t("budget.hoursLeft", Durations.format(left));
    }

    private static String plainMoney(long cents) {
        return java.math.BigDecimal.valueOf(cents).movePointLeft(2).toPlainString().replace('.', ',');
    }

    private static String percent(double ratio) {
        return ratio < 0 ? "" : Math.round(ratio * 100) + " %";
    }

    private static String mainCurrency(List<Usage> usages) {
        var counts = new HashMap<String, Integer>();
        usages.forEach(u -> counts.merge(u.project().currency(), 1, Integer::sum));
        return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("EUR");
    }

    private String share(Usage usage) {
        double ratio = admin ? usage.worstRatio() : usage.hourRatio();
        if (ratio < 0) {
            return I18n.t("project.noLimit");
        }
        return Math.round(ratio * 100) + " %";
    }

    private final class Renderer extends JPanel implements ListCellRenderer<Usage> {
        private Usage usage;
        private boolean selected;

        Renderer() {
            setOpaque(false);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends Usage> list, Usage value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            usage = value;
            selected = isSelected;
            getAccessibleContext().setAccessibleName(value.project().name() + ", " + share(value));
            return this;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                int w = getWidth();
                var shape = new RoundRectangle2D.Float(2, 3, w - 4f, getHeight() - 6f, 12, 12);
                g.setColor(selected ? Theme.ACCENT_SOFT : Theme.SURFACE_ALT);
                g.fill(shape);
                g.setColor(selected ? Theme.alpha(Theme.ACCENT, 90) : Theme.STROKE);
                g.draw(shape);
                var p = usage.project();
                double ratio = admin ? usage.worstRatio() : usage.hourRatio();
                new Glyph(p.archived() ? Glyph.Kind.ARCHIVE : Glyph.Kind.FOLDER, 16,
                        p.archived() ? Theme.TEXT_DISABLED : BudgetBar.colorFor(ratio)).paintIcon(this, g, 16, 16);

                g.setFont(Theme.BODY_STRONG);
                g.setColor(p.archived() ? Theme.TEXT_SECONDARY : Theme.TEXT);
                var fm = g.getFontMetrics();
                var shareText = share(usage);
                g.setFont(Theme.CAPTION_STRONG);
                var sm = g.getFontMetrics();
                int shareWidth = sm.stringWidth(shareText);
                g.setColor(ratio < 0 ? Theme.TEXT_SECONDARY : BudgetBar.colorFor(ratio));
                g.drawString(shareText, w - 16 - shareWidth, 14 + sm.getAscent());
                g.setFont(Theme.BODY_STRONG);
                g.setColor(p.archived() ? Theme.TEXT_SECONDARY : Theme.TEXT);
                g.drawString(Theme.fit(p.name(), fm, w - 60 - shareWidth - 24), 42, 14 + fm.getAscent());

                g.setFont(Theme.CAPTION);
                g.setColor(Theme.TEXT_SECONDARY);
                var cm = g.getFontMetrics();
                g.drawString(Theme.fit(line(usage), cm, w - 60), 42, 38 + cm.getAscent());
                BudgetBar.paint(g, 42, 62, w - 58, 6, ratio);
            } finally {
                g.dispose();
            }
        }

        private String line(Usage u) {
            var p = u.project();
            var text = new StringBuilder(Durations.format(u.total())).append(" h");
            if (p.hasHourBudget()) {
                text.append(" / ").append(Durations.format(p.hourBudget())).append(" h");
            }
            if (admin && p.isPriced()) {
                text.append("  ·  ").append(ProjectBudgets.money(u.costCents(), p.currency(), I18n.locale()));
                if (p.hasMoneyBudget()) {
                    text.append(" / ").append(ProjectBudgets.money(p.budgetCents(), p.currency(), I18n.locale()));
                }
            }
            if (!u.running().isZero()) {
                text.append("  ·  ").append(I18n.t("budget.running"));
            }
            return text.toString();
        }
    }

    /** Right-hand side: everything about one project. */
    private final class Detail extends JPanel {

        Detail() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(new EmptyBorder(0, 0, 0, 6));
        }

        void show(Usage usage) {
            removeAll();
            if (usage == null) {
                var empty = new JLabel(I18n.t(report == null ? "budget.loading" : "budget.empty"));
                empty.setFont(Theme.BODY);
                empty.setForeground(Theme.TEXT_SECONDARY);
                add(left(empty));
                revalidate();
                repaint();
                return;
            }
            var p = usage.project();
            var today = LocalDate.now(context.clock());
            var name = new JLabel(p.name());
            name.setFont(Theme.SUBTITLE);
            add(left(name));
            if (!p.description().isEmpty()) {
                add(Box.createVerticalStrut(4));
                var description = new JLabel("<html><div style='width:360px'>" + Text.html(p.description()) + "</div></html>");
                description.setFont(Theme.BODY);
                description.setForeground(Theme.TEXT_SECONDARY);
                add(left(description));
            }
            add(Box.createVerticalStrut(6));
            var level = p.archived() ? I18n.t("project.archived") : I18n.t("budget.level." + usage.level().name());
            var chip = new JLabel(level, new Dot(p.archived() ? Theme.TEXT_DISABLED : BudgetBar.colorFor(usage.worstRatio()), 8), JLabel.LEADING);
            chip.setFont(Theme.CAPTION_STRONG);
            chip.setIconTextGap(6);
            add(left(chip));
            add(Box.createVerticalStrut(16));

            if (p.hasHourBudget()) {
                add(meter(I18n.t("project.hourBudget"), usage.hourRatio(),
                        I18n.t("budget.hoursOf", Durations.format(usage.total()), Durations.format(p.hourBudget())),
                        hoursLeft(p.hourBudget().minus(usage.total()))));
                add(Box.createVerticalStrut(12));
            }
            if (admin && p.hasMoneyBudget()) {
                var locale = I18n.locale();
                add(meter(I18n.t("project.moneyBudget"), usage.moneyRatio(),
                        I18n.t("budget.moneyOf", ProjectBudgets.money(usage.costCents(), p.currency(), locale),
                                ProjectBudgets.money(p.budgetCents(), p.currency(), locale)),
                        !p.isPriced() ? I18n.t("project.rateNeeded")
                                : usage.remainingCents() < 0
                                ? I18n.t("budget.moneyOver", ProjectBudgets.money(-usage.remainingCents(), p.currency(), locale))
                                : I18n.t("budget.moneyLeft", ProjectBudgets.money(usage.remainingCents(), p.currency(), locale))));
                add(Box.createVerticalStrut(12));
            }

            var facts = new Form();
            facts.row(I18n.t("budget.col.spent"), value(Durations.format(usage.total()) + " h"
                    + (usage.running().isZero() ? "" : "  (" + I18n.t("budget.runningNow", Durations.format(usage.running())) + ")")));
            if (admin && p.isPriced()) {
                facts.row(I18n.t("project.rate"), value(ProjectBudgets.money(p.rateCents(), p.currency(), I18n.locale())
                        + " " + I18n.t("project.perHour")));
            }
            facts.row(I18n.t("budget.pace"), value(I18n.t("budget.paceValue", String.format(I18n.locale(), "%.1f", usage.dailyPaceHours()))));
            usage.remaining().ifPresent(left -> facts.row(I18n.t("budget.runsOut"), value(usage.runsOutOn(today)
                    .map(d -> d.isAfter(today) ? I18n.longDate(d) : I18n.t("budget.alreadyUsed"))
                    .orElse(I18n.t("budget.noPace")))));
            if (p.deadline() != null) {
                facts.row(I18n.t("project.deadline"), value(I18n.longDate(p.deadline())
                        + (p.deadline().isBefore(today) ? "  ·  " + I18n.t("budget.overdue") : "")));
                usage.forecastAtDeadline(today).ifPresent(f -> {
                    var limit = p.effectiveHourLimit();
                    var text = I18n.t("budget.forecastValue", Durations.format(f));
                    var label = value(text);
                    if (!limit.isZero() && f.compareTo(limit) > 0) {
                        label.setForeground(Theme.NEGATIVE);
                        label.setText(text + "  ·  " + I18n.t("budget.forecastOver", Durations.format(f.minus(limit))));
                    }
                    facts.row(I18n.t("budget.forecast"), label);
                });
            }
            if (usage.firstDay() != null) {
                facts.row(I18n.t("budget.period"), value(I18n.shortDate(usage.firstDay()) + " – " + I18n.shortDate(usage.lastDay())));
            }
            facts.row(I18n.t("budget.entries"), value(Integer.toString(usage.entries())));
            add(left(facts));

            if (!usage.byMonth().isEmpty()) {
                add(Box.createVerticalStrut(14));
                add(left(heading(I18n.t("budget.byMonth"))));
                add(Box.createVerticalStrut(6));
                add(left(new MonthBars(usage.byMonth(), YearMonth.now(context.clock()))));
            }
            if (!usage.byUser().isEmpty() && (admin || usage.byUser().containsKey(user.id()))) {
                add(Box.createVerticalStrut(14));
                add(left(heading(I18n.t("budget.byPerson"))));
                add(Box.createVerticalStrut(6));
                long max = usage.byUser().values().stream().mapToLong(Duration::toMinutes).max().orElse(1);
                usage.byUser().forEach((id, d) -> {
                    if (admin || id.equals(user.id())) {
                        add(left(new PersonBar(names.getOrDefault(id, "?"), d, max)));
                    }
                });
            }
            add(Box.createVerticalGlue());
            revalidate();
            repaint();
        }

        private JComponent meter(String title, double ratio, String used, String left) {
            var panel = Theme.panel(new BorderLayout(0, 6));
            var top = Theme.panel(new BorderLayout());
            var t = new JLabel(title);
            t.setFont(Theme.BODY_STRONG);
            var pct = new JLabel(ratio < 0 ? "" : Math.round(ratio * 100) + " %");
            pct.setFont(Theme.BODY_STRONG);
            pct.setForeground(BudgetBar.colorFor(ratio));
            top.add(t, BorderLayout.WEST);
            top.add(pct, BorderLayout.EAST);
            var bar = new BudgetBar(10);
            bar.set(ratio);
            var bottom = Theme.panel(new BorderLayout());
            var u = new JLabel(used);
            u.setFont(Theme.CAPTION);
            u.setForeground(Theme.TEXT_SECONDARY);
            var l = new JLabel(left);
            l.setFont(Theme.CAPTION_STRONG);
            l.setForeground(ratio >= 1 ? Theme.NEGATIVE : Theme.TEXT_SECONDARY);
            bottom.add(u, BorderLayout.WEST);
            bottom.add(l, BorderLayout.EAST);
            panel.add(top, BorderLayout.NORTH);
            panel.add(bar, BorderLayout.CENTER);
            panel.add(bottom, BorderLayout.SOUTH);
            return left(panel);
        }

        private JLabel value(String text) {
            var label = new JLabel(text);
            label.setFont(Theme.BODY);
            return label;
        }

        private JLabel heading(String text) {
            var label = new JLabel(text);
            label.setFont(Theme.BODY_STRONG);
            label.setForeground(Theme.TEXT_SECONDARY);
            return label;
        }

        private JComponent left(JComponent c) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
            return c;
        }
    }

    /** One line per person: name, bar, hours. */
    private static final class PersonBar extends JComponent {
        private final String name;
        private final Duration time;
        private final long max;

        PersonBar(String name, Duration time, long max) {
            this.name = name;
            this.time = time;
            this.max = Math.max(1, max);
            setToolTipText(name + ": " + Durations.format(time) + " h");
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(300, 26);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                g.setFont(Theme.BODY);
                var fm = g.getFontMetrics();
                int labelWidth = Math.min(160, getWidth() / 3);
                g.setColor(Theme.TEXT);
                g.drawString(Theme.fit(name, fm, labelWidth - 8), 0, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                var hours = Durations.format(time) + " h";
                int hoursWidth = fm.stringWidth(hours);
                g.setColor(Theme.TEXT_SECONDARY);
                g.drawString(hours, getWidth() - hoursWidth, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                float barWidth = getWidth() - labelWidth - hoursWidth - 12;
                float y = getHeight() / 2f - 4;
                g.setColor(Theme.alpha(Theme.STROKE_STRONG, 90));
                g.fill(new RoundRectangle2D.Float(labelWidth, y, barWidth, 8, 8, 8));
                g.setColor(Theme.ACCENT);
                g.fill(new RoundRectangle2D.Float(labelWidth, y, Math.max(8, barWidth * time.toMinutes() / max), 8, 8, 8));
            } finally {
                g.dispose();
            }
        }
    }

    /** Hours per month for the last twelve months. */
    private static final class MonthBars extends JComponent {
        private final List<YearMonth> months = new ArrayList<>();
        private final List<Long> values = new ArrayList<>();

        MonthBars(Map<YearMonth, Duration> data, YearMonth current) {
            for (int i = 11; i >= 0; i--) {
                var month = current.minusMonths(i);
                months.add(month);
                values.add(data.getOrDefault(month, Duration.ZERO).toMinutes());
            }
            setToolTipText("");
        }

        @Override
        public String getToolTipText(java.awt.event.MouseEvent event) {
            int index = Math.min(11, Math.max(0, event.getX() * 12 / Math.max(1, getWidth())));
            return I18n.monthYear(months.get(index)) + ": " + Durations.format(Duration.ofMinutes(values.get(index))) + " h";
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(360, 92);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                long max = Math.max(60, values.stream().mapToLong(Long::longValue).max().orElse(60));
                g.setFont(Theme.CAPTION);
                var fm = g.getFontMetrics();
                int chartHeight = getHeight() - fm.getHeight() - 6;
                float slot = getWidth() / 12f;
                float barWidth = Math.max(6, slot * 0.56f);
                for (int i = 0; i < 12; i++) {
                    float x = i * slot + (slot - barWidth) / 2;
                    float h = values.get(i) == 0 ? 2 : Math.max(4, chartHeight * values.get(i) / (float) max);
                    g.setColor(i == 11 ? Theme.ACCENT : Theme.alpha(Theme.ACCENT, values.get(i) == 0 ? 40 : 150));
                    g.fill(new RoundRectangle2D.Float(x, chartHeight - h, barWidth, h, 4, 4));
                    if (i % 2 == 1 || getWidth() > 520) {
                        var label = I18n.monthYear(months.get(i)).substring(0, Math.min(3, I18n.monthYear(months.get(i)).length()));
                        g.setColor(Theme.TEXT_SECONDARY);
                        g.drawString(label, x + (barWidth - fm.stringWidth(label)) / 2, getHeight() - fm.getDescent());
                    }
                }
            } finally {
                g.dispose();
            }
        }
    }
}
