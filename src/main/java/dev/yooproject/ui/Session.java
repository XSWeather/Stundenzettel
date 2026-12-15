package dev.yooproject.ui;

import dev.yooproject.model.User;
import dev.yooproject.service.TimeClock;
import dev.yooproject.service.Timesheet;
import dev.yooproject.storage.StorageException;

import java.io.IOException;
import java.util.function.Consumer;

final class Session {

    private final AppContext context;
    private final User user;
    private final Timesheet sheet;
    private final TimeClock clock;
    private final AccountSaver saver;
    private boolean closed;

    private Session(AppContext context, User user, Timesheet sheet, Consumer<IOException> onSaveError) {
        this.context = context;
        this.user = user;
        this.sheet = sheet;
        this.clock = new TimeClock(sheet, context::org);
        this.saver = new AccountSaver(user.id(), sheet, context.repository(), onSaveError);
    }

    static Session open(AppContext context, User user, Consumer<IOException> onSaveError) throws StorageException {
        var data = context.repository().loadAccount(user.id());
        var sheet = new Timesheet(data, user.email(), false, context.clock());
        sheet.dailyLimit(() -> context.org().dailyLimit());
        sheet.vacationNeedsApproval(!user.isAdmin());
        sheet.projectChoices(() -> context.structure().projectNamesFor(user.id()));
        return new Session(context, user, sheet, onSaveError);
    }

    AppContext context() {
        return context;
    }

    User user() {
        return user;
    }

    Timesheet sheet() {
        return sheet;
    }

    TimeClock clock() {
        return clock;
    }

    void flush() {
        saver.flushNow();
    }

    synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        saver.close();
    }
}
