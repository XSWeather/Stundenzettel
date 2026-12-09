package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.service.TimeClock;

import java.awt.AWTException;
import java.awt.Frame;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.util.logging.Logger;

final class TrayBridge {

    private static final Logger LOG = Logger.getLogger(TrayBridge.class.getName());

    private final TrayIcon icon;
    private final Session session;
    private final MenuItem toggle;
    private String lastTooltip = "";

    private TrayBridge(TrayIcon icon, Session session, MenuItem toggle) {
        this.icon = icon;
        this.session = session;
        this.toggle = toggle;
    }

    static TrayBridge install(MainWindow window, Session session) {
        if (!SystemTray.isSupported()) {
            return new TrayBridge(null, session, null);
        }
        try {
            var tray = SystemTray.getSystemTray();
            var size = tray.getTrayIconSize();
            var icon = new TrayIcon(Theme.icon(Math.max(16, Math.max(size.width, size.height))), I18n.t("app.name"));
            icon.setImageAutoSize(true);
            var menu = new PopupMenu();
            var open = new MenuItem(I18n.t("tray.open"));
            open.addActionListener(e -> bringToFront(window));
            var toggle = new MenuItem(I18n.t("clock.in"));
            toggle.addActionListener(e -> javax.swing.SwingUtilities.invokeLater(window::toggleClock));
            var exit = new MenuItem(I18n.t("tray.exit"));
            exit.addActionListener(e -> javax.swing.SwingUtilities.invokeLater(() -> {
                bringToFront(window);
                window.requestExit();
            }));
            menu.add(open);
            menu.add(toggle);
            menu.addSeparator();
            menu.add(exit);
            icon.setPopupMenu(menu);
            icon.addActionListener(e -> bringToFront(window));
            tray.add(icon);
            var bridge = new TrayBridge(icon, session, toggle);
            bridge.update();
            return bridge;
        } catch (AWTException | RuntimeException e) {
            LOG.info(() -> "System tray unavailable: " + e.getMessage());
            return new TrayBridge(null, session, null);
        }
    }

    private static void bringToFront(Frame window) {
        javax.swing.SwingUtilities.invokeLater(() -> {
            window.setVisible(true);
            window.setExtendedState(window.getExtendedState() & ~Frame.ICONIFIED);
            window.toFront();
            window.requestFocus();
        });
    }

    void update() {
        if (icon == null) {
            return;
        }
        var clock = session.clock();
        var status = clock.status();
        var tooltip = I18n.t("app.name") + " · " + I18n.t("clock.status." + status.name())
                + (status == TimeClock.Status.OFF ? "" : " · " + Durations.clock(clock.runningNet()).substring(0,
                Durations.clock(clock.runningNet()).lastIndexOf(':')));
        if (!tooltip.equals(lastTooltip)) {
            lastTooltip = tooltip;
            icon.setToolTip(tooltip);
            toggle.setLabel(status == TimeClock.Status.OFF ? I18n.t("clock.in") : I18n.t("clock.out"));
        }
    }

    void notify(Dialogs.Tone tone, String title, String text) {
        if (icon == null) {
            return;
        }
        var type = switch (tone) {
            case ERROR -> TrayIcon.MessageType.ERROR;
            case WARNING -> TrayIcon.MessageType.WARNING;
            default -> TrayIcon.MessageType.INFO;
        };
        icon.displayMessage(title, text, type);
    }

    void remove() {
        if (icon != null) {
            SystemTray.getSystemTray().remove(icon);
        }
    }
}
