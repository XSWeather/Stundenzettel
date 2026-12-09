package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.model.User;
import dev.yooproject.service.TimeClock;
import dev.yooproject.service.Timesheet;
import dev.yooproject.storage.StorageException;

import javax.swing.AbstractAction;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.time.Duration;

final class MainWindow extends JFrame {

    private static final int SHORTCUT = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();

    interface Controller {
        void logout();

        void exit();

        void rebuild();
    }

    private final Session session;
    private final Controller controller;
    private final Toaster toaster;
    private final PageHost host = new PageHost();
    private final NavigationRail rail;
    private final TimesheetPage timesheet;
    private final AuditPage audit;
    private final StructurePage structurePage;
    private final TeamPage team;
    private final IdleMonitor idle;
    private final Timer heartbeat = new Timer(1000, e -> tick());
    private final TrayBridge tray;
    private final ClockEvents clockEvents = new ClockEvents();
    private Page viewing;
    private AccountSaver viewingSaver;
    private boolean saveErrorShown;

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
        this.team = user.isAdmin() ? new TeamPage(context, user, session.sheet(), toaster, this::openEmployee) : null;
        this.audit = user.isAdmin() ? new AuditPage(context, user, session.sheet()) : null;
        this.structurePage = user.isAdmin() ? new StructurePage(context, toaster) : null;

        rail = new NavigationRail(item -> navigate(item.id()));
        rail.add(new NavigationRail.Item("timesheet", Glyph.Kind.CALENDAR, I18n.t("nav.timesheet"), false));
        if (team != null) {
            rail.add(new NavigationRail.Item("team", Glyph.Kind.TEAM, I18n.t("nav.team"), false));
            rail.add(new NavigationRail.Item("structure", Glyph.Kind.TEAM, I18n.t("nav.structure"), false));
            rail.add(new NavigationRail.Item("audit", Glyph.Kind.AUDIT, I18n.t("nav.audit"), false));
        }
        rail.add(new NavigationRail.Item("settings", Glyph.Kind.SETTINGS, I18n.t("nav.settings"), true));
        rail.add(new NavigationRail.Item("logout", Glyph.Kind.LOGOUT, I18n.t("nav.logout"), true));
        rail.select("timesheet");

        var root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.add(sidebar(), BorderLayout.WEST);
        host.setBorder(new EmptyBorder(20, 22, 18, 22));
        root.add(host, BorderLayout.CENTER);
        setContentPane(root);
        host.show(timesheet, 0);

        session.clock().addListener(clockEvents);
        idle = new IdleMonitor(session.clock()::markActivity);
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
            }

            @Override
            public void windowDeactivated(WindowEvent e) {
                flushAll();
            }
        });
        setMinimumSize(new Dimension(1220, 760));
        setSize(1480, 920);
        setLocationRelativeTo(null);
        heartbeat.start();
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

    private JComponent sidebar() {
        var user = session.user();
        var panel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(Theme.SIDEBAR);
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(Theme.STROKE);
                g.drawLine(getWidth() - 1, 0, getWidth() - 1, getHeight());
            }
        };
        panel.setPreferredSize(new Dimension(236, 0));

        var logo = new JLabel(I18n.t("app.name"), new ImageIcon(Theme.icon(28).getScaledInstance(28, 28, Image.SCALE_SMOOTH)), JLabel.LEADING);
        logo.setFont(Theme.SUBTITLE);
        logo.setIconTextGap(10);
        var company = session.context().org().company();
        var brand = Theme.panel(new BorderLayout(0, 2));
        brand.setBorder(new EmptyBorder(22, 22, 18, 16));
        brand.add(logo, BorderLayout.NORTH);
        if (!company.isEmpty()) {
            var org = new JLabel(company);
            org.setFont(Theme.CAPTION);
            org.setForeground(Theme.TEXT_SECONDARY);
            org.setBorder(new EmptyBorder(0, 38, 0, 0));
            brand.add(org, BorderLayout.SOUTH);
        }

        var profile = new JLabel("<html><b>" + escape(user.displayName()) + "</b><br><span style='color:"
                + Theme.hex(Theme.TEXT_SECONDARY) + "'>" + escape(I18n.label(user.role())) + "</span></html>",
                Avatar.of(user.initials(), user.id(), 34), JLabel.LEADING);
        profile.setIconTextGap(10);
        profile.setToolTipText(user.email());
        profile.setBorder(new EmptyBorder(14, 20, 18, 12));

        panel.add(brand, BorderLayout.NORTH);
        panel.add(rail, BorderLayout.CENTER);
        panel.add(profile, BorderLayout.SOUTH);
        return panel;
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void navigate(String id) {
        switch (id) {
            case "timesheet" -> show(viewing != null ? viewing : timesheet);
            case "team" -> show(team);
            case "structure" -> show(structurePage);
            case "audit" -> {
                if (viewingSaver != null) {
                    viewingSaver.flushNow();
                }
                show(audit);
            }
            case "settings" -> openSettings();
            case "logout" -> requestLogout();
            default -> {
            }
        }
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

    private void openSettings() {
        activeTimesheet().commit();
        var outcome = new SettingsDialog(this, session).open();
        if (outcome.rebuild()) {
            controller.rebuild();
        } else {
            timesheet.repaint();
        }
    }

    private void tick() {
        try {
            idle.poll();
            session.clock().tick();
            if (host.current() instanceof Page page) {
                page.tick();
            }
            tray.update();
        } catch (RuntimeException e) {
            Thread.getDefaultUncaughtExceptionHandler().uncaughtException(Thread.currentThread(), e);
        }
    }

    private void recoverStaleSession() {
        try {
            session.clock().recoverStale().ifPresent(entry -> Dialogs.message(this, Dialogs.Tone.WARNING,
                    I18n.t("clock.staleTitle"), I18n.t("clock.staleText", entry.start(), entry.end(), Durations.format(entry.net()))));
        } catch (IllegalArgumentException | IllegalStateException e) {
            toaster.show(Dialogs.Tone.WARNING, I18n.t("clock.staleTitle"), Dialogs.error(e));
        }
    }

    private void bindShortcuts() {
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Z, SHORTCUT), () -> activeTimesheet().undo());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Y, SHORTCUT), () -> activeTimesheet().redo());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_Z, SHORTCUT | InputEvent.SHIFT_DOWN_MASK), () -> activeTimesheet().redo());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_N, SHORTCUT), () -> activeTimesheet().addEntry());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_E, SHORTCUT), () -> activeTimesheet().exportCsv());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_P, SHORTCUT), () -> activeTimesheet().print());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_T, SHORTCUT), () -> activeTimesheet().goToday());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_C, SHORTCUT | InputEvent.SHIFT_DOWN_MASK), () -> activeTimesheet().copyDay());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_V, SHORTCUT | InputEvent.SHIFT_DOWN_MASK), () -> activeTimesheet().pasteDay());
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, InputEvent.ALT_DOWN_MASK), () -> activeTimesheet().step(-1));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, InputEvent.ALT_DOWN_MASK), () -> activeTimesheet().step(1));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, SHORTCUT), this::openSettings);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0), this::showShortcuts);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_K, SHORTCUT), this::toggleClock);
    }

    private void bind(KeyStroke key, Runnable action) {
        var name = "shortcut-" + key;
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(key, name);
        getRootPane().getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    void toggleClock() {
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
    }

    private void showShortcuts() {
        Dialogs.message(this, Dialogs.Tone.INFO, I18n.t("shortcuts.title"), I18n.t("shortcuts.text"));
    }

    private void requestLogout() {
        rail.select(host.current() == team ? "team" : host.current() == structurePage ? "structure"
                : host.current() == audit ? "audit" : "timesheet");
        if (Dialogs.confirm(this, I18n.t("nav.logout"), I18n.t("logout.confirm"), I18n.t("nav.logout"), false)) {
            controller.logout();
        }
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

    private final class ClockEvents implements TimeClock.Listener {
        @Override
        public void idleDetected(Duration idleTime) {
            notifyUser(Dialogs.Tone.INFO, I18n.t("clock.idleTitle"), I18n.t("clock.idleText", idleTime.toMinutes()));
        }

        @Override
        public void returnedFromIdle(Duration idleTime) {
            javax.swing.SwingUtilities.invokeLater(() -> {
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
    }
}
