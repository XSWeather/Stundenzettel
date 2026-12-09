package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;

import javax.swing.SwingUtilities;
import java.awt.Window;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class ErrorReporter implements Thread.UncaughtExceptionHandler {

    private static final Logger LOG = Logger.getLogger(ErrorReporter.class.getName());
    private static final long QUIET_NANOS = 8_000_000_000L;

    private long lastShown;

    public static void install() {
        var reporter = new ErrorReporter();
        Thread.setDefaultUncaughtExceptionHandler(reporter);
        SwingUtilities.invokeLater(() -> Thread.currentThread().setUncaughtExceptionHandler(reporter));
    }

    @Override
    public void uncaughtException(Thread thread, Throwable error) {
        LOG.log(Level.SEVERE, "Unhandled error in " + thread.getName(), error);
        if (error instanceof OutOfMemoryError || error instanceof StackOverflowError) {
            return;
        }
        SwingUtilities.invokeLater(() -> notifyUser(error));
    }

    private void notifyUser(Throwable error) {
        long now = System.nanoTime();
        if (now - lastShown < QUIET_NANOS) {
            return;
        }
        lastShown = now;
        for (var window : Window.getWindows()) {
            if (window.isActive() && window instanceof javax.swing.RootPaneContainer container
                    && container.getRootPane().getClientProperty(Toaster.class) instanceof Toaster toaster) {
                toaster.show(Dialogs.Tone.ERROR, I18n.t("error.unexpected.title"), I18n.t("error.unexpected.text"));
                return;
            }
        }
    }
}
