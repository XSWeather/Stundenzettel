package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.User;
import dev.yooproject.storage.InstanceLock;
import dev.yooproject.storage.StorageException;

import java.awt.Desktop;
import java.awt.Frame;
import java.awt.Rectangle;
import java.awt.Taskbar;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class App implements MainWindow.Controller {

    private static final Logger LOG = Logger.getLogger(App.class.getName());

    private final AppContext context;
    private final InstanceLock lock;
    private LoginWindow login;
    private MainWindow main;
    private Session session;
    private boolean exiting;

    public App(AppContext context, InstanceLock lock) {
        this.context = context;
        this.lock = lock;
    }

    public void start() {
        Runtime.getRuntime().addShutdownHook(new Thread(this::emergencySave, "shutdown-save"));
        integrateDesktop();
        showLogin(null);
    }

    private void integrateDesktop() {
        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            Taskbar.getTaskbar().setIconImage(Theme.icon(256));
        }
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
            Desktop.getDesktop().setQuitHandler((event, response) -> {
                response.cancelQuit();
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (main != null) {
                        main.requestExit();
                    } else {
                        exit();
                    }
                });
            });
        }
    }

    private void showLogin(Rectangle bounds) {
        login = new LoginWindow(context, this::signedIn, this::relocalizeLogin, this::exit);
        if (bounds != null) {
            login.setBounds(bounds);
        }
        login.setVisible(true);
    }

    private void relocalizeLogin() {
        var bounds = login.getBounds();
        login.dispose();
        showLogin(bounds);
    }

    private void signedIn(User user) {
        try {
            session = Session.open(context, user, this::saveFailed);
        } catch (StorageException e) {
            LOG.log(Level.SEVERE, "Account of " + user.email() + " could not be opened", e);
            Dialogs.message(login, Dialogs.Tone.ERROR, I18n.t("error.storage.title"),
                    I18n.t(e.getMessage()) + "\n\n" + e.file());
            return;
        }
        LOG.info(() -> "Signed in: " + user.email());
        login.dispose();
        login = null;
        openMain(null, Frame.NORMAL);
    }

    private void openMain(Rectangle bounds, int state) {
        main = new MainWindow(session, this);
        if (bounds != null) {
            main.setBounds(bounds);
        }
        main.setExtendedState(state);
        main.setVisible(true);
    }

    private void saveFailed(IOException error) {
        if (main != null) {
            main.showSaveError(error);
        }
    }

    @Override
    public void logout() {
        var bounds = main.getBounds();
        main.shutdown();
        main = null;
        session.close();
        session = null;
        showLogin(new Rectangle(bounds.x + (bounds.width - 1040) / 2, bounds.y + (bounds.height - 680) / 2, 1040, 680));
    }

    @Override
    public void rebuild() {
        var preferences = context.preferences();
        I18n.use(preferences.language());
        Theme.apply(Accent.parse(preferences.accent()));
        Theme.install();
        var bounds = main.getBounds();
        int state = main.getExtendedState();
        main.shutdown();
        openMain(bounds, state);
    }

    @Override
    public void exit() {
        if (exiting) {
            return;
        }
        exiting = true;
        try {
            if (main != null) {
                main.shutdown();
                main = null;
            }
            if (session != null) {
                session.close();
                session = null;
            }
            if (login != null) {
                login.dispose();
            }
            lock.close();
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "Shutdown incomplete", e);
        } finally {
            LOG.info("Application closed");
            System.exit(0);
        }
    }

    private void emergencySave() {
        var current = session;
        if (current != null && !exiting) {
            LOG.info("Saving on system shutdown");
            current.close();
        }
    }
}
