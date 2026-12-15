package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.model.Text;
import dev.yooproject.model.User;
import dev.yooproject.service.ProjectBudgets;
import dev.yooproject.service.TimeClock;
import dev.yooproject.service.Timesheet;
import dev.yooproject.storage.StorageException;

import javax.swing.AbstractAction;
import javax.swing.Box;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

final class MainWindow extends JFrame {

    private static final int SHORTCUT = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
    private static final int BUDGET_REFRESH_MS = 5 * 60 * 1000;

    /** "Ctrl+" / "Strg+" / "⌘" as the person knows it. */
    private static String mod() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac") ? "⌘" : I18n.t("key.ctrl");
    }

    interface Controller {
        void logout();

        void exit();

        void rebuild();

        /** The current session was ended elsewhere (history page, password reset); back to sign-in. */
        void sessionEnded();
    }

    private final Session session;
    private final Controller controller;
    private final Toaster toaster;
    private final PageHost host = new PageHost();
    private final NavigationRail rail;
    private final TimesheetPage timesheet;
    private final ProjectsPage projects;
    private final SessionsPage sessions;
    private final AuditPage audit;
    private final StructurePage structurePage;
    private final TeamPage team;
    private final LeavePage leavePage;
    private final IdleMonitor idle;
    private final Timer heartbeat = new Timer(1000, e -> tick());
    private final Timer budgetTimer = new Timer(BUDGET_REFRESH_MS, e -> {
        refreshBudgetBadge();
        refreshLeave();
    });
    private final TrayBridge tray;
    private final ClockEvents clockEvents = new ClockEvents();
    private final JPanel root = new JPanel(new BorderLayout());
    private final ClockPill clockPill = new ClockPill();
    private JComponent sidebar;
    private Page viewing;
    private AccountSaver viewingSaver;
    private boolean saveErrorShown;
    private boolean budgetLoading;
    private boolean ending;
    private LockScreen lockScreen;
    private boolean locked;
    private long lastInputMillis = System.currentTimeMillis();

    MainWindow(Session session, Controller controller) {
        super(I18n.t("app.name"));
        this.session = session;
        this.controller = controller;
        setIconImages(Theme.appIcons());
        setGlassPane(new Scrim());
        this.toaster = new Toaster(getRootPane());

        var user = session.user();
        var context = session.context();
        this.timesheet = new TimesheetPage(context, user, user, session.sheet(), session.clock(), toaster, null);
        this.projects = new ProjectsPage(context, user, session.sheet(), toaster);
        this.sessions = new SessionsPage(context, user, toaster, this::requestLogout);
        this.team = user.isAdmin() ? new TeamPage(context, user, session.sheet(), toaster, this::openEmployee, this::openSessionsOf) : null;
        this.audit = user.isAdmin() ? new AuditPage(context, user, session.sheet()) : null;
        this.structurePage = user.isAdmin() ? new StructurePage(context, toaster) : null;
        this.leavePage = user.isAdmin() ? new LeavePage(context, user, toaster, this::closeViewing, this::leaveBadge) : null;

        rail = new NavigationRail(item -> navigate(item.id()));
        rail.section(I18n.t("nav.section.work"));
        rail.add(new NavigationRail.Item("timesheet", Glyph.Kind.CALENDAR, I18n.t("nav.timesheet"), false, mod() + "1"));
        rail.add(new NavigationRail.Item("projects", Glyph.Kind.WALLET, I18n.t(user.isAdmin() ? "nav.projects" : "nav.myProjects"),
                false, mod() + "2"));
        if (team != null) {
            rail.section(I18n.t("nav.section.admin"));
            rail.add(new NavigationRail.Item("team", Glyph.Kind.TEAM, I18n.t("nav.team"), false, mod() + "3"));
            rail.add(new NavigationRail.Item("leave", Glyph.Kind.CALENDAR, I18n.t("nav.leave"), false, mod() + "7"));
            rail.add(new NavigationRail.Item("structure", Glyph.Kind.TREE, I18n.t("nav.structure"), false, mod() + "4"));
            rail.add(new NavigationRail.Item("audit", Glyph.Kind.AUDIT, I18n.t("nav.audit"), false, mod() + "5"));
        }
        rail.section(I18n.t("nav.section.account"));
        rail.add(new NavigationRail.Item("sessions", Glyph.Kind.HISTORY, I18n.t("nav.sessions"), false,
                mod() + (team != null ? "6" : "3")));
        rail.add(new NavigationRail.Item("settings", Glyph.Kind.SETTINGS, I18n.t("nav.settings"), true, mod() + ","));
        rail.add(new NavigationRail.Item("lock", Glyph.Kind.LOCK, I18n.t("lock.action"), true, mod() + "L"));
        rail.add(new NavigationRail.Item("logout", Glyph.Kind.LOGOUT, I18n.t("nav.logout"), true));
        rail.select("timesheet");
        rail.setCompact(context.preferences().compactSidebar());

        root.setBackground(Theme.BACKGROUND);
        sidebar = sidebar();
        root.add(sidebar, BorderLayout.WEST);
        host.setBorder(new EmptyBorder(20, 22, 18, 22));
        root.add(host, BorderLayout.CENTER);
        setContentPane(root);
        host.show(timesheet, 0);

        session.clock().addListener(clockEvents);
        idle = new IdleMonitor(this::userActivity);
        tray = TrayBridge.install(this, session);
        bindShortcuts();

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                requestExit();
            }

            @Override
            public void windowOpened(WindowEvent e) {
                timesheet.focusDefault();
                recoverStaleSession();
                refreshBudgetBadge();
                refreshLeave();
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                flushAll();
            }
        });
        setMinimumSize(new Dimension(1180, 760));
        setSize(1480, 920);
        setLocationRelativeTo(null);
        heartbeat.start();
        budgetTimer.start();
        updateClockBadge();
    }

    Toaster toaster() {
        return toaster;
    }

    void showSaveError(IOException error) {
        toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(error));
        if (!saveErrorShown) {
            saveErrorShown = true;
            Dialogs.message(this, Dialogs.Tone.ERROR, I18n.t("error.save.title"), I18n.t("error.save.text", Dialogs.error(error)));
        }
    }

    // ---------------------------------------------------------------- sidebar

    private JComponent sidebar() {
        boolean compact = rail.isCompact();
        var panel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(Theme.SIDEBAR);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(Theme.STROKE);
                g.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
            }
        };
        panel.setPreferredSize(new Dimension(compact ? 76 : 244, 0));

        var logo = new JLabel(compact ? null : I18n.t("app.name"),
                new ImageIcon(Theme.icon(28).getScaledInstance(28, 28, Image.SCALE_SMOOTH)), JLabel.LEADING);
        logo.setFont(Theme.SUBTITLE);
        logo.setIconTextGap(10);
        var collapse = FluentButton.icon(new Glyph(Glyph.Kind.SIDEBAR, 16, Theme.TEXT_SECONDARY),
                I18n.t(compact ? "nav.expand" : "nav.collapse") + "  (" + mod() + "B)");
        collapse.addActionListener(e -> toggleSidebar());

        var brandRow = Theme.panel(new BorderLayout());
        brandRow.add(logo, BorderLayout.CENTER);
        brandRow.add(collapse, compact ? BorderLayout.SOUTH : BorderLayout.EAST);
        var brand = Theme.panel(new BorderLayout(0, 2));
        brand.setBorder(compact ? new EmptyBorder(18, 16, 8, 14) : new EmptyBorder(20, 22, 8, 12));
        brand.add(brandRow, BorderLayout.NORTH);
        var company = session.context().org().company();
        if (!company.isEmpty() && !compact) {
            var org = new JLabel(company);
            org.setFont(Theme.CAPTION);
            org.setForeground(Theme.TEXT_SECONDARY);
            org.setBorder(new EmptyBorder(0, 38, 0, 0));
            brand.add(org, BorderLayout.CENTER);
        }
        var search = new SearchButton(compact);
        var searchRow = Theme.panel(new BorderLayout());
        searchRow.setBorder(compact ? new EmptyBorder(8, 12, 6, 12) : new EmptyBorder(10, 12, 6, 12));
        searchRow.add(search, BorderLayout.CENTER);

        var top = Theme.panel(new BorderLayout());
        top.add(brand, BorderLayout.NORTH);
        top.add(searchRow, BorderLayout.SOUTH);

        clockPill.setCompact(compact);
        var bottom = Theme.panel(new BorderLayout(0, 6));
        var pillRow = Theme.panel(new BorderLayout());
        pillRow.setBorder(new EmptyBorder(0, 12, 0, 12));
        pillRow.add(clockPill, BorderLayout.CENTER);
        bottom.add(pillRow, BorderLayout.NORTH);
        bottom.add(new ProfileButton(compact), BorderLayout.SOUTH);

        panel.add(top, BorderLayout.NORTH);
        panel.add(rail, BorderLayout.CENTER);
        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    void toggleSidebarForTest() {
        toggleSidebar();
    }

    void openPaletteForTest() {
        openPalette();
    }

    private void toggleSidebar() {
        boolean compact = !rail.isCompact();
        rail.setCompact(compact);
        session.context().preferences().compactSidebar(compact);
        root.remove(sidebar);
        sidebar = sidebar();
        root.add(sidebar, BorderLayout.WEST);
        root.revalidate();
        root.repaint();
    }

    // ---------------------------------------------------------------- navigation

    private void navigate(String id) {
        switch (id) {
            case "timesheet" -> show(viewing != null ? viewing : timesheet);
            case "projects" -> show(projects);
            case "team" -> show(team);
            case "structure" -> show(structurePage);
            case "sessions" -> show(sessions);
            case "leave" -> show(leavePage);
            case "audit" -> {
                if (viewingSaver != null) {
                    viewingSaver.flushNow();
                }
                show(audit);
            }
            case "settings" -> openSettings("general");
            case "lock" -> lock();
            case "logout" -> requestLogout();
            default -> {
            }
        }
    }

    /** Opens a section by id as if chosen in the menu. */
    void go(String id) {
        if (id.equals("settings") || id.equals("logout") || id.equals("lock")) {
            navigate(id);
            return;
        }
        if (pageFor(id) == null) {
            return;
        }
        rail.select(id);
        navigate(id);
    }

    private Page pageFor(String id) {
        return switch (id) {
            case "timesheet" -> timesheet;
            case "projects" -> projects;
            case "team" -> team;
            case "structure" -> structurePage;
            case "sessions" -> sessions;
            case "leave" -> leavePage;
            case "audit" -> audit;
            default -> null;
        };
    }

    private void show(Page page) {
        if (page == null) {
            return;
        }
        host.show(page, 0);
        page.activated();
        page.focusDefault();
    }

    private void openEmployee(User employee) {
        closeViewing();
        try {
            var context = session.context();
            var data = context.repository().loadAccount(employee.id());
            var sheet = new Timesheet(data, session.user().email(), true, context.clock());
            sheet.projectChoices(() -> context.structure().projectNamesFor(employee.id()));
            viewingSaver = new AccountSaver(employee.id(), sheet, context.repository(), this::showSaveError);
            viewing = new TimesheetPage(context, employee, session.user(), sheet, null, toaster, () -> {
                closeViewing();
                rail.select("team");
                show(team);
            });
            rail.select("timesheet");
            show(viewing);
        } catch (StorageException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
        }
    }

    private void openSessionsOf(User user) {
        rail.select("sessions");
        host.show(sessions, 0);
        sessions.showUser(user.id());
    }

    private void closeViewing() {
        if (viewing != null) {
            viewing.dispose();
            viewing = null;
        }
        if (viewingSaver != null) {
            viewingSaver.close();
            viewingSaver = null;
        }
    }

    private TimesheetPage activeTimesheet() {
        return host.current() instanceof TimesheetPage page ? page : timesheet;
    }

    private void openSettings(String section) {
        activeTimesheet().commit();
        var outcome = new SettingsDialog(this, session).open(section);
        if (outcome.rebuild()) {
            controller.rebuild();
        } else {
            timesheet.repaint();
            if (host.current() instanceof Page page) {
                page.activated();
            }
        }
    }

    // ---------------------------------------------------------------- live state

    private void tick() {
        try {
            idle.poll();
            session.clock().tick();
            if (host.current() instanceof Page page) {
                page.tick();
            }
            tray.update();
            updateClockBadge();
            clockPill.repaint();
            checkAutoLock();
            var sessionsService = session.context().sessions();
            sessionsService.touch();
            if (!ending && !sessionsService.currentValid()) {
                ending = true;
                SwingUtilities.invokeLater(controller::sessionEnded);
            }
        } catch (RuntimeException e) {
            Thread.getDefaultUncaughtExceptionHandler().uncaughtException(Thread.currentThread(), e);
        }
    }

    // ---------------------------------------------------------------- vacation requests

    private void leaveBadge(int count) {
        rail.badge("leave", count > 0 ? new NavigationRail.Badge(Integer.toString(count), Theme.ACCENT) : null);
    }

    /** Admins: number of open requests on the menu. Employees: tell them about decisions once. */
    private void refreshLeave() {
        var leave = session.context().leave();
        var user = session.user();
        new SwingWorker<Object, Void>() {
            @Override
            protected Object doInBackground() throws Exception {
                return user.isAdmin() ? (Object) leave.pending().size() : leave.unseen(user.id());
            }

            @Override
            protected void done() {
                try {
                    var result = get();
                    if (result instanceof Integer count) {
                        leaveBadge(count);
                        return;
                    }
                    @SuppressWarnings("unchecked")
                    var decisions = (List<dev.yooproject.model.LeaveDecision>) result;
                    if (decisions.isEmpty()) {
                        return;
                    }
                    var format = java.time.format.DateTimeFormatter.ofPattern("dd.MM.");
                    for (var d : decisions) {
                        var range = format.format(d.from()) + " – " + format.format(d.to());
                        if (d.approved()) {
                            toaster.show(Dialogs.Tone.SUCCESS, I18n.t("leave.yourApproved"), I18n.t("leave.yourApprovedText", range, d.decidedBy()));
                        } else {
                            toaster.show(Dialogs.Tone.WARNING, I18n.t("leave.yourRejected"), I18n.t("leave.yourRejectedText", range,
                                    d.decidedBy(), d.comment().isBlank() ? "–" : d.comment()));
                        }
                    }
                    leave.markSeen(user.id());
                    session.flush();
                    timesheet.activated();
                } catch (Exception e) {
                    // not important enough to bother the person
                }
            }
        }.execute();
    }

    // ---------------------------------------------------------------- lock

    private void userActivity() {
        lastInputMillis = System.currentTimeMillis();
        if (!locked) {
            session.clock().markActivity();
        }
    }

    private void checkAutoLock() {
        int minutes = session.context().org().security().autoLockMinutes();
        if (locked || minutes <= 0 || ending) {
            return;
        }
        if (System.currentTimeMillis() - lastInputMillis < minutes * 60_000L) {
            return;
        }
        for (var window : getOwnedWindows()) {
            if (window.isShowing() && window instanceof java.awt.Dialog dialog && dialog.isModal()) {
                return;
            }
        }
        lock();
    }

    /** Hides everything behind the password; the clock keeps running. */
    void lock() {
        if (locked || ending) {
            return;
        }
        flushAll();
        javax.swing.MenuSelectionManager.defaultManager().clearSelectedPath();
        locked = true;
        lockScreen = new LockScreen(session, this::unlock, () -> {
            ending = true;
            controller.logout();
        });
        setContentPane(lockScreen);
        getRootPane().revalidate();
        repaint();
        lockScreen.start();
    }

    private void unlock() {
        if (!locked) {
            return;
        }
        lockScreen.stop();
        lockScreen = null;
        locked = false;
        lastInputMillis = System.currentTimeMillis();
        setContentPane(root);
        getRootPane().revalidate();
        repaint();
        session.clock().markActivity();
        if (host.current() instanceof Page page) {
            page.activated();
            page.focusDefault();
        }
        toaster.show(Dialogs.Tone.SUCCESS, I18n.t("lock.welcomeBack"), I18n.t("lock.welcomeText", session.user().displayName()));
    }

    boolean isLocked() {
        return locked;
    }

    private void updateClockBadge() {
        var clock = session.clock();
        switch (clock.status()) {
            case RUNNING -> rail.badge("timesheet", new NavigationRail.Badge(Durations.format(clock.runningNet()), Theme.POSITIVE));
            case PAUSED -> rail.badge("timesheet", new NavigationRail.Badge(I18n.t("nav.badge.paused"), Theme.WARNING));
            case OFF -> rail.badge("timesheet", null);
        }
    }

    private void refreshBudgetBadge() {
        if (budgetLoading) {
            return;
        }
        budgetLoading = true;
        var context = session.context();
        var live = session.sheet().snapshot();
        new SwingWorker<ProjectBudgets.Report, Void>() {
            @Override
            protected ProjectBudgets.Report doInBackground() {
                return context.budgetReport(session.user(), live);
            }

            @Override
            protected void done() {
                budgetLoading = false;
                try {
                    var report = get();
                    var own = session.user().isAdmin() ? null
                            : context.structure().projectsFor(session.user().id()).stream().map(p -> p.id()).toList();
                    long exceeded = report.projects().stream().filter(u -> !u.project().archived()
                            && (own == null || own.contains(u.project().id())) && u.level() == ProjectBudgets.Level.EXCEEDED).count();
                    long warning = report.projects().stream().filter(u -> !u.project().archived()
                            && (own == null || own.contains(u.project().id())) && u.level() == ProjectBudgets.Level.WARNING).count();
                    rail.badge("projects", exceeded > 0 ? new NavigationRail.Badge(Long.toString(exceeded), Theme.NEGATIVE)
                            : warning > 0 ? new NavigationRail.Badge(Long.toString(warning), Theme.WARNING) : null);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    rail.badge("projects", null);
                }
            }
        }.execute();
    }

    /** Warns when time is being booked on a project that is close to or over its budget. */
    private void checkProjectBudget(String projectName) {
        var context = session.context();
        var project = context.structure().projectByName(projectName).orElse(null);
        if (project == null || project.effectiveHourLimit().isZero()) {
            return;
        }
        var live = session.sheet().snapshot();
        new SwingWorker<ProjectBudgets.Report, Void>() {
            @Override
            protected ProjectBudgets.Report doInBackground() {
                return context.budgetReport(session.user(), live);
            }

            @Override
            protected void done() {
                try {
                    get().of(project.id()).ifPresent(usage -> {
                        var left = usage.remaining().orElse(Duration.ZERO);
                        if (usage.level() == ProjectBudgets.Level.EXCEEDED) {
                            notifyUser(Dialogs.Tone.ERROR, I18n.t("budget.alertTitle", project.name()),
                                    I18n.t("budget.alertExceeded", Durations.format(left.negated())));
                        } else if (usage.level() == ProjectBudgets.Level.WARNING) {
                            notifyUser(Dialogs.Tone.WARNING, I18n.t("budget.alertTitle", project.name()),
                                    I18n.t("budget.alertWarning", Math.round(usage.worstRatio() * 100), Durations.format(left)));
                        }
                    });
                    refreshBudgetBadge();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException ignored) {
                    // the badge refresh will report problems
                }
            }
        }.execute();
    }

    private void recoverStaleSession() {
        try {
            session.clock().recoverStale().ifPresent(entry -> Dialogs.message(this, Dialogs.Tone.WARNING,
                    I18n.t("clock.staleTitle"), I18n.t("clock.staleText", entry.start(), entry.end(), Durations.format(entry.net()))));
        } catch (IllegalArgumentException | IllegalStateException e) {
            toaster.show(Dialogs.Tone.WARNING, I18n.t("clock.staleTitle"), Dialogs.error(e));
        }
    }

    // ---------------------------------------------------------------- keyboard and commands

    private void bindShortcuts() {
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Z, SHORTCUT), () -> activeTimesheet().undo());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Y, SHORTCUT), () -> activeTimesheet().redo());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Z, SHORTCUT | InputEvent.SHIFT_DOWN_MASK), () -> activeTimesheet().redo());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_N, SHORTCUT), () -> onTimesheet(TimesheetPage::addEntry));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_E, SHORTCUT), () -> onTimesheet(TimesheetPage::exportCsv));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_P, SHORTCUT), () -> onTimesheet(TimesheetPage::print));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_T, SHORTCUT), () -> onTimesheet(TimesheetPage::goToday));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_C, SHORTCUT | InputEvent.SHIFT_DOWN_MASK), () -> activeTimesheet().copyDay());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_V, SHORTCUT | InputEvent.SHIFT_DOWN_MASK), () -> activeTimesheet().pasteDay());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, InputEvent.ALT_DOWN_MASK), () -> onTimesheet(p -> p.step(-1)));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, InputEvent.ALT_DOWN_MASK), () -> onTimesheet(p -> p.step(1)));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, SHORTCUT), () -> openSettings("general"));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0), this::showShortcuts);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_K, SHORTCUT), this::toggleClock);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_P, SHORTCUT | InputEvent.SHIFT_DOWN_MASK), this::openPalette);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_B, SHORTCUT), this::toggleSidebar);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_L, SHORTCUT), this::lock);
        var order = new ArrayList<String>(List.of("timesheet", "projects"));
        if (team != null) {
            order.addAll(List.of("team", "structure", "audit"));
        }
        order.add("sessions");
        if (team != null) {
            order.add("leave");
        }
        for (int i = 0; i < order.size(); i++) {
            var id = order.get(i);
            bind(KeyStroke.getKeyStroke(KeyEvent.VK_1 + i, SHORTCUT), () -> go(id));
        }
    }

    /** Timesheet commands switch to the timesheet first, so a shortcut never acts on a page that is not visible. */
    private void onTimesheet(java.util.function.Consumer<TimesheetPage> action) {
        if (!(host.current() instanceof TimesheetPage)) {
            go("timesheet");
        }
        action.accept(activeTimesheet());
    }

    private void bind(KeyStroke key, Runnable action) {
        var name = "shortcut-" + key;
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(key, name);
        getRootPane().getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (!locked) {
                    action.run();
                }
            }
        });
    }

    private void openPalette() {
        var nav = I18n.t("palette.cat.nav");
        var work = I18n.t("palette.cat.time");
        var app = I18n.t("palette.cat.app");
        var list = new ArrayList<CommandPalette.Command>();
        list.add(new CommandPalette.Command(I18n.t("nav.timesheet"), nav, Glyph.Kind.CALENDAR, mod() + "1", () -> go("timesheet")));
        list.add(new CommandPalette.Command(I18n.t(session.user().isAdmin() ? "nav.projects" : "nav.myProjects"), nav,
                Glyph.Kind.WALLET, mod() + "2", () -> go("projects")));
        if (team != null) {
            list.add(new CommandPalette.Command(I18n.t("nav.team"), nav, Glyph.Kind.TEAM, mod() + "3", () -> go("team")));
            list.add(new CommandPalette.Command(I18n.t("nav.structure"), nav, Glyph.Kind.TREE, mod() + "4", () -> go("structure")));
            list.add(new CommandPalette.Command(I18n.t("nav.audit"), nav, Glyph.Kind.AUDIT, mod() + "5", () -> go("audit")));
        }
        list.add(new CommandPalette.Command(I18n.t("nav.sessions"), nav, Glyph.Kind.HISTORY, mod() + (team != null ? "6" : "3"),
                () -> go("sessions")));
        var status = session.clock().status();
        list.add(new CommandPalette.Command(I18n.t(status == TimeClock.Status.OFF ? "clock.in" : "clock.out"), work,
                status == TimeClock.Status.OFF ? Glyph.Kind.PLAY : Glyph.Kind.STOP, mod() + "K", this::toggleClock));
        if (status != TimeClock.Status.OFF) {
            list.add(new CommandPalette.Command(I18n.t(status == TimeClock.Status.RUNNING ? "clock.pause" : "clock.resume"), work,
                    status == TimeClock.Status.RUNNING ? Glyph.Kind.PAUSE : Glyph.Kind.PLAY, "", this::pauseOrResume));
        }
        list.add(new CommandPalette.Command(I18n.t("palette.newEntry"), work, Glyph.Kind.PLUS, mod() + "N", () -> onTimesheet(TimesheetPage::addEntry)));
        list.add(new CommandPalette.Command(I18n.t("palette.today"), work, Glyph.Kind.CALENDAR, mod() + "T", () -> onTimesheet(TimesheetPage::goToday)));
        list.add(new CommandPalette.Command(I18n.t("palette.prevMonth"), work, Glyph.Kind.CALENDAR, "Alt+←", () -> onTimesheet(p -> p.step(-1))));
        list.add(new CommandPalette.Command(I18n.t("palette.nextMonth"), work, Glyph.Kind.CALENDAR, "Alt+→", () -> onTimesheet(p -> p.step(1))));
        list.add(new CommandPalette.Command(I18n.t("palette.copyDay"), work, Glyph.Kind.CALENDAR, mod() + "Shift+C", () -> onTimesheet(TimesheetPage::copyDay)));
        list.add(new CommandPalette.Command(I18n.t("palette.pasteDay"), work, Glyph.Kind.CALENDAR, mod() + "Shift+V", () -> onTimesheet(TimesheetPage::pasteDay)));
        list.add(new CommandPalette.Command(I18n.t("palette.submit"), work, Glyph.Kind.SEND, "", () -> onTimesheet(TimesheetPage::submitMonth)));
        list.add(new CommandPalette.Command(I18n.t("palette.export"), work, Glyph.Kind.EXPORT, mod() + "E", () -> onTimesheet(TimesheetPage::exportCsv)));
        list.add(new CommandPalette.Command(I18n.t("palette.print"), work, Glyph.Kind.PRINT, mod() + "P", () -> onTimesheet(TimesheetPage::print)));
        if (session.user().isAdmin()) {
            var admin = I18n.t("palette.cat.admin");
            list.add(new CommandPalette.Command(I18n.t("structure.newProject"), admin, Glyph.Kind.FOLDER, "", () -> {
                go("projects");
                new ProjectDialog(this, session.context().structure(), null).open().ifPresent(p -> {
                    try {
                        session.context().updateStructure(session.context().structure().withProject(p));
                        toaster.show(Dialogs.Tone.SUCCESS, I18n.t("project.savedTitle"), I18n.t("project.created", p.name()));
                        projects.reload();
                    } catch (IOException e) {
                        toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
                    }
                });
            }));
            list.add(new CommandPalette.Command(I18n.t("nav.leave"), admin, Glyph.Kind.CALENDAR, mod() + "7", () -> go("leave")));
            list.add(new CommandPalette.Command(I18n.t("team.add"), admin, Glyph.Kind.USER, "", () -> {
                go("team");
                team.addEmployee();
            }));
            list.add(new CommandPalette.Command(I18n.t("settings.security"), admin, Glyph.Kind.SHIELD, "", () -> openSettings("security")));
            list.add(new CommandPalette.Command(I18n.t("settings.delivery"), admin, Glyph.Kind.SEND, "", () -> openSettings("delivery")));
        }
        list.add(new CommandPalette.Command(I18n.t("nav.settings"), app, Glyph.Kind.SETTINGS, mod() + ",", () -> openSettings("general")));
        list.add(new CommandPalette.Command(I18n.t("settings.changePassword"), app, Glyph.Kind.KEY, "", () -> openSettings("account")));
        list.add(new CommandPalette.Command(I18n.t(rail.isCompact() ? "nav.expand" : "nav.collapse"), app, Glyph.Kind.SIDEBAR,
                mod() + "B", this::toggleSidebar));
        list.add(new CommandPalette.Command(I18n.t("shortcuts.title"), app, Glyph.Kind.COMMAND, "F1", this::showShortcuts));
        list.add(new CommandPalette.Command(I18n.t("lock.action"), app, Glyph.Kind.LOCK, mod() + "L", this::lock));
        list.add(new CommandPalette.Command(I18n.t("nav.switchUser"), app, Glyph.Kind.USER, "", this::requestLogout));
        list.add(new CommandPalette.Command(I18n.t("nav.logout"), app, Glyph.Kind.LOGOUT, "", this::requestLogout));
        list.add(new CommandPalette.Command(I18n.t("palette.exit"), app, Glyph.Kind.ERROR, "", this::requestExit));
        new CommandPalette(this, list).openAndRun();
    }

    void toggleClock() {
        if (locked) {
            toFront();
            return;
        }
        var clock = session.clock();
        try {
            switch (clock.status()) {
                case OFF -> clock.clockIn("", "");
                case RUNNING, PAUSED -> clock.clockOut();
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            Dialogs.message(this, Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
        }
        timesheet.tick();
        updateClockBadge();
    }

    private void pauseOrResume() {
        var clock = session.clock();
        try {
            switch (clock.status()) {
                case RUNNING -> clock.pause();
                case PAUSED -> clock.resume();
                case OFF -> clock.clockIn("", "");
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            Dialogs.message(this, Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
        }
        timesheet.tick();
        updateClockBadge();
    }

    private void showShortcuts() {
        var text = I18n.t("shortcuts.text");
        if (mod().equals("⌘")) {
            text = text.replace("Ctrl+", "⌘").replace("Strg+", "⌘");
        }
        Dialogs.message(this, Dialogs.Tone.INFO, I18n.t("shortcuts.title"), text);
    }

    void requestLogout() {
        var current = host.current();
        for (var id : List.of("timesheet", "projects", "team", "structure", "audit", "sessions")) {
            if (pageFor(id) == current || (id.equals("timesheet") && current == viewing && viewing != null)) {
                rail.select(id);
            }
        }
        var clock = session.clock();
        if (clock.status() != TimeClock.Status.OFF) {
            var running = Durations.clock(clock.runningNet());
            int choice = Dialogs.choose(this, Dialogs.Tone.WARNING, I18n.t("nav.logout"),
                    I18n.t("logout.running", running), I18n.t("logout.stopAndLeave"), I18n.t("logout.keepRunning"),
                    I18n.t("common.cancel"));
            if (choice < 0 || choice == 2) {
                return;
            }
            if (choice == 0) {
                try {
                    clock.clockOut();
                } catch (IllegalArgumentException | IllegalStateException e) {
                    Dialogs.message(this, Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
                    return;
                }
            }
        } else if (!Dialogs.confirm(this, I18n.t("nav.logout"), I18n.t("logout.confirm"), I18n.t("nav.logout"), false)) {
            return;
        }
        ending = true;
        controller.logout();
    }

    void requestExit() {
        var clock = session.clock();
        if (clock.status() != TimeClock.Status.OFF) {
            int choice = Dialogs.choose(this, Dialogs.Tone.WARNING, I18n.t("exit.title"), I18n.t("exit.running"),
                    I18n.t("exit.clockOut"), I18n.t("exit.keepRunning"), I18n.t("common.cancel"));
            if (choice < 0 || choice == 2) {
                return;
            }
            if (choice == 0) {
                try {
                    clock.clockOut();
                } catch (IllegalArgumentException | IllegalStateException e) {
                    toaster.show(Dialogs.Tone.WARNING, I18n.t("error.action.title"), Dialogs.error(e));
                    return;
                }
            }
        }
        controller.exit();
    }

    void flushAll() {
        activeTimesheet().commit();
        timesheet.commit();
        session.flush();
        if (viewingSaver != null) {
            viewingSaver.flushNow();
        }
    }

    void shutdown() {
        heartbeat.stop();
        budgetTimer.stop();
        session.clock().removeListener(clockEvents);
        flushAll();
        closeViewing();
        timesheet.dispose();
        if (audit != null) {
            audit.dispose();
        }
        idle.close();
        tray.remove();
        dispose();
    }

    private void notifyUser(Dialogs.Tone tone, String title, String text) {
        if (!session.sheet().preferences().notifications()) {
            return;
        }
        if (isActive()) {
            toaster.show(tone, title, text);
        } else {
            tray.notify(tone, title, text);
            toaster.show(tone, title, text);
        }
    }

    // ---------------------------------------------------------------- sidebar widgets

    /** Search field look-alike that opens the command palette. */
    private final class SearchButton extends JPanel {
        {
            setLayout(null);
            setOpaque(false);
        }

        private final boolean compact;
        private boolean hover;

        SearchButton(boolean compact) {
            this.compact = compact;
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(I18n.t("palette.title") + "  (" + mod() + "Shift+P)");
            getAccessibleContext().setAccessibleName(I18n.t("palette.title"));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    openPalette();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE) {
                        openPalette();
                    }
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    repaint();
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(compact ? 44 : 200, 34);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                var shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 9, 9);
                g.setColor(hover ? Theme.SURFACE : Theme.alpha(Theme.SURFACE, 170));
                g.fill(shape);
                g.setColor(isFocusOwner() ? Theme.ACCENT : Theme.STROKE);
                g.draw(shape);
                int iconX = compact ? (getWidth() - 14) / 2 : 11;
                new Glyph(Glyph.Kind.SEARCH, 14, Theme.TEXT_SECONDARY).paintIcon(this, g, iconX, (getHeight() - 14) / 2);
                if (compact) {
                    return;
                }
                g.setFont(Theme.BODY);
                g.setColor(Theme.TEXT_SECONDARY);
                var fm = g.getFontMetrics();
                var hint = mod() + "⇧P";
                g.setFont(Theme.CAPTION);
                var cm = g.getFontMetrics();
                int hintWidth = cm.stringWidth(hint) + 10;
                g.setColor(Theme.alpha(Theme.STROKE_STRONG, 120));
                g.fill(new RoundRectangle2D.Float(getWidth() - hintWidth - 7, 8, hintWidth, getHeight() - 16, 6, 6));
                g.setColor(Theme.TEXT_SECONDARY);
                g.drawString(hint, getWidth() - hintWidth - 2, (getHeight() - cm.getHeight()) / 2 + cm.getAscent());
                g.setFont(Theme.BODY);
                g.drawString(Theme.fit(I18n.t("palette.short"), fm, getWidth() - 40 - hintWidth), 32,
                        (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            } finally {
                g.dispose();
            }
        }
    }

    /** Current clock state in the sidebar with a one-click pause/resume/start. */
    private final class ClockPill extends JPanel {
        {
            setLayout(null);
            setOpaque(false);
        }

        private boolean compact;
        private boolean hoverButton;
        private boolean hover;

        ClockPill() {
            setFocusable(true);
            getAccessibleContext().setAccessibleName(I18n.t("nav.timesheet"));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (onButton(e.getX())) {
                        pauseOrResume();
                    } else {
                        go("timesheet");
                    }
                    repaint();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    hoverButton = false;
                    repaint();
                }
            });
            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    boolean over = onButton(e.getX());
                    if (over != hoverButton) {
                        hoverButton = over;
                        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        repaint();
                    }
                }
            });
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_SPACE || e.getKeyCode() == KeyEvent.VK_ENTER) {
                        pauseOrResume();
                        repaint();
                    }
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    repaint();
                }
            });
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("");
        }

        void setCompact(boolean value) {
            compact = value;
            revalidate();
        }

        private boolean onButton(int x) {
            return compact || x >= getWidth() - 40;
        }

        @Override
        public String getToolTipText(MouseEvent event) {
            var clock = session.clock();
            var state = clock.state().orElse(null);
            var text = switch (clock.status()) {
                case RUNNING -> I18n.t("pill.running", Durations.clock(clock.runningNet()));
                case PAUSED -> I18n.t("pill.paused", Durations.clock(clock.runningNet()));
                case OFF -> I18n.t("pill.off", Durations.format(clock.netToday()));
            };
            if (state != null && !state.project().isEmpty()) {
                text += " · " + state.project();
            }
            return text;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(compact ? 44 : 200, compact ? 40 : 52);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                var clock = session.clock();
                var status = clock.status();
                var color = switch (status) {
                    case RUNNING -> Theme.POSITIVE;
                    case PAUSED -> Theme.WARNING;
                    case OFF -> Theme.TEXT_DISABLED;
                };
                var shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, 12, 12);
                g.setColor(status == TimeClock.Status.OFF ? Theme.alpha(Theme.SURFACE, hover ? 230 : 150)
                        : Theme.mix(Theme.SURFACE, color, hover ? 0.10 : 0.06));
                g.fill(shape);
                g.setColor(isFocusOwner() ? Theme.ACCENT : status == TimeClock.Status.OFF ? Theme.STROKE : Theme.alpha(color, 90));
                g.draw(shape);

                int buttonSize = 28;
                int bx = compact ? (getWidth() - buttonSize) / 2 : getWidth() - buttonSize - 10;
                int by = (getHeight() - buttonSize) / 2;
                g.setColor(hoverButton ? Theme.ACCENT_HOVER : Theme.ACCENT);
                g.fill(new java.awt.geom.Ellipse2D.Float(bx, by, buttonSize, buttonSize));
                var glyph = status == TimeClock.Status.RUNNING ? Glyph.Kind.PAUSE : Glyph.Kind.PLAY;
                new Glyph(glyph, 12, Theme.SURFACE).paintIcon(this, g, bx + 8, by + 8);
                if (compact) {
                    return;
                }
                g.setColor(color);
                g.fill(new java.awt.geom.Ellipse2D.Float(12, 14, 8, 8));
                g.setFont(Theme.CAPTION_STRONG);
                g.setColor(Theme.TEXT);
                var fm = g.getFontMetrics();
                var title = switch (status) {
                    case RUNNING -> I18n.t("pill.title.running");
                    case PAUSED -> I18n.t("pill.title.paused");
                    case OFF -> I18n.t("pill.title.off");
                };
                g.drawString(Theme.fit(title, fm, getWidth() - 80), 26, 12 + fm.getAscent() - 2);
                g.setFont(Theme.BODY_STRONG.deriveFont(15f));
                var vm = g.getFontMetrics();
                var value = status == TimeClock.Status.OFF ? Durations.format(clock.netToday()) + " h"
                        : Durations.clock(clock.runningNet());
                g.drawString(value, 12, getHeight() - 10);
            } finally {
                g.dispose();
            }
        }
    }

    /** Avatar, name and role; opens the account menu. */
    private final class ProfileButton extends JPanel {
        {
            setLayout(null);
            setOpaque(false);
        }

        private final boolean compact;
        private boolean hover;

        ProfileButton(boolean compact) {
            this.compact = compact;
            var user = session.user();
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(user.email());
            getAccessibleContext().setAccessibleName(user.displayName());
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    openMenu();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
            addKeyListener(new KeyAdapter() {
                @Override
                public void keyPressed(KeyEvent e) {
                    if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE
                            || e.getKeyCode() == KeyEvent.VK_DOWN) {
                        openMenu();
                    }
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override
                public void focusGained(FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(FocusEvent e) {
                    repaint();
                }
            });
        }

        private void openMenu() {
            var user = session.user();
            var menu = new JPopupMenu();
            var head = new JLabel("<html><b>" + Text.html(user.displayName()) + "</b><br><span style='color:"
                    + Theme.hex(Theme.TEXT_SECONDARY) + "'>" + Text.html(user.email()) + "</span></html>");
            head.setBorder(new EmptyBorder(8, 14, 8, 14));
            menu.add(head);
            menu.addSeparator();
            menu.add(item(I18n.t("settings.account"), Glyph.Kind.USER, () -> openSettings("account")));
            menu.add(item(I18n.t("settings.changePassword"), Glyph.Kind.KEY, () -> openSettings("account")));
            menu.add(item(I18n.t("nav.sessions"), Glyph.Kind.HISTORY, () -> go("sessions")));
            menu.add(item(I18n.t("palette.title"), Glyph.Kind.COMMAND, MainWindow.this::openPalette));
            menu.add(item(I18n.t("shortcuts.title"), Glyph.Kind.INFO, MainWindow.this::showShortcuts));
            menu.addSeparator();
            menu.add(item(I18n.t("lock.action") + "   " + mod() + "L", Glyph.Kind.LOCK, MainWindow.this::lock));
            menu.add(item(I18n.t("nav.switchUser"), Glyph.Kind.USER, MainWindow.this::requestLogout));
            menu.add(item(I18n.t("nav.logout"), Glyph.Kind.LOGOUT, MainWindow.this::requestLogout));
            menu.show(this, 8, -menu.getPreferredSize().height - 4);
        }

        private JMenuItem item(String text, Glyph.Kind glyph, Runnable action) {
            var item = new JMenuItem(text, new Glyph(glyph, 14, Theme.TEXT_SECONDARY));
            item.setIconTextGap(10);
            item.addActionListener(e -> SwingUtilities.invokeLater(action));
            return item;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(compact ? 76 : 244, 64);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                var user = session.user();
                g.setColor(Theme.STROKE);
                g.drawLine(14, 0, getWidth() - 14, 0);
                if (hover || isFocusOwner()) {
                    var shape = new RoundRectangle2D.Float(8, 6, getWidth() - 16f, getHeight() - 12f, 10, 10);
                    g.setColor(Theme.alpha(Theme.SURFACE, 170));
                    g.fill(shape);
                    if (isFocusOwner()) {
                        g.setColor(Theme.ACCENT);
                        g.draw(shape);
                    }
                }
                var avatar = Avatar.of(user.initials(), user.id(), 34);
                int ax = compact ? (getWidth() - 34) / 2 : 18;
                avatar.paintIcon(this, g, ax, (getHeight() - 34) / 2);
                if (compact) {
                    return;
                }
                g.setFont(Theme.BODY_STRONG);
                g.setColor(Theme.TEXT);
                var fm = g.getFontMetrics();
                int textX = 62;
                g.drawString(Theme.fit(user.displayName(), fm, getWidth() - textX - 34), textX, getHeight() / 2 - 2);
                g.setFont(Theme.CAPTION);
                g.setColor(Theme.TEXT_SECONDARY);
                var cm = g.getFontMetrics();
                g.drawString(Theme.fit(I18n.label(user.role()), cm, getWidth() - textX - 34), textX, getHeight() / 2 + cm.getHeight() - 1);
                new Glyph(Glyph.Kind.CHEVRON_RIGHT, 12, Theme.TEXT_SECONDARY).paintIcon(this, g, getWidth() - 30, (getHeight() - 12) / 2);
            } finally {
                g.dispose();
            }
        }
    }

    private final class ClockEvents implements TimeClock.Listener {
        @Override
        public void idleDetected(Duration idleTime) {
            notifyUser(Dialogs.Tone.INFO, I18n.t("clock.idleTitle"), I18n.t("clock.idleText", idleTime.toMinutes()));
        }

        @Override
        public void returnedFromIdle(Duration idleTime) {
            SwingUtilities.invokeLater(() -> {
                int choice = Dialogs.choose(MainWindow.this, Dialogs.Tone.INFO, I18n.t("clock.returnTitle"),
                        I18n.t("clock.returnText", idleTime.toMinutes()), I18n.t("clock.countPause"), I18n.t("clock.countWork"));
                session.clock().resolveIdle(choice != 1);
                timesheet.tick();
            });
        }

        @Override
        public void targetReached(Duration target) {
            notifyUser(Dialogs.Tone.SUCCESS, I18n.t("clock.targetTitle"), I18n.t("clock.targetText", Durations.format(target)));
        }

        @Override
        public void limitApproaching(Duration remaining) {
            notifyUser(Dialogs.Tone.WARNING, I18n.t("clock.limitTitle"), I18n.t("clock.limitText", Math.max(1, remaining.toMinutes())));
        }

        @Override
        public void autoStopped(Duration limit) {
            notifyUser(Dialogs.Tone.WARNING, I18n.t("clock.stoppedTitle"), I18n.t("clock.stoppedText", limit.toHours()));
        }

        @Override
        public void breakAdded(Duration added) {
            toaster.show(Dialogs.Tone.INFO, I18n.t("clock.breakTitle"), I18n.t("clock.breakText", added.toMinutes()));
        }

        @Override
        public void projectStarted(String project) {
            SwingUtilities.invokeLater(() -> checkProjectBudget(project));
        }
    }
}
