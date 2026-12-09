package dev.yooproject.ui;

import dev.yooproject.service.Timesheet;
import dev.yooproject.storage.Repository;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

final class AccountSaver {

    private static final Logger LOG = Logger.getLogger(AccountSaver.class.getName());
    private static final int DELAY_MS = 400;

    private final String userId;
    private final Timesheet sheet;
    private final Repository repository;
    private final Consumer<IOException> onError;
    private final Runnable listener = this::changed;
    private final Timer timer = new Timer(DELAY_MS, e -> flush());
    private final ExecutorService io;
    private volatile boolean dirty;
    private boolean closed;

    AccountSaver(String userId, Timesheet sheet, Repository repository, Consumer<IOException> onError) {
        this.userId = userId;
        this.sheet = sheet;
        this.repository = repository;
        this.onError = onError;
        this.io = Executors.newSingleThreadExecutor(runnable -> {
            var thread = new Thread(runnable, "save-" + userId.substring(0, 8));
            thread.setDaemon(false);
            return thread;
        });
        timer.setRepeats(false);
        sheet.addListener(listener);
    }

    private void changed() {
        dirty = true;
        timer.restart();
    }

    void flush() {
        if (!dirty || closed) {
            return;
        }
        dirty = false;
        var snapshot = sheet.snapshot();
        io.execute(() -> {
            try {
                repository.saveAccount(userId, snapshot);
            } catch (IOException e) {
                dirty = true;
                LOG.log(Level.WARNING, "Saving account failed", e);
                SwingUtilities.invokeLater(() -> onError.accept(e));
            }
        });
    }

    void flushNow() {
        timer.stop();
        var snapshot = sheet.snapshot();
        dirty = false;
        var task = io.submit(() -> {
            repository.saveAccount(userId, snapshot);
            return null;
        });
        try {
            task.get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "Final save failed", e);
        }
    }

    void close() {
        if (closed) {
            return;
        }
        flushNow();
        closed = true;
        sheet.removeListener(listener);
        io.shutdown();
        try {
            if (!io.awaitTermination(10, TimeUnit.SECONDS)) {
                LOG.warning("Save executor did not terminate in time");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
