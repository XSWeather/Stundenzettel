package dev.yooproject.ui;

import dev.yooproject.export.ReportService;
import dev.yooproject.model.User;
import dev.yooproject.service.ProjectBudgets;
import dev.yooproject.service.SessionService;
import dev.yooproject.storage.StorageException;
import dev.yooproject.model.OrgSettings;
import dev.yooproject.model.Structure;
import dev.yooproject.security.Crypto;
import dev.yooproject.service.AuthService;
import dev.yooproject.storage.Repository;
import dev.yooproject.storage.StructureStore;
import dev.yooproject.storage.UiPreferences;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class AppContext {

    private static final Logger LOG = Logger.getLogger(AppContext.class.getName());

    /** Shared, always current organisation settings (also read by services created before the context). */
    public static final class OrgRef {
        private volatile OrgSettings value;

        public OrgRef(OrgSettings value) {
            this.value = value;
        }

        public OrgSettings get() {
            return value;
        }

        void set(OrgSettings next) {
            value = next;
        }
    }

    private final Path dataDirectory;
    private final Repository repository;
    private final StructureStore structures;
    private final AuthService auth;
    private final SessionService sessions;
    private final dev.yooproject.storage.BlobStore storage;
    private final dev.yooproject.service.LeaveService leave;
    private final Crypto crypto;
    private final UiPreferences preferences;
    private final ReportService reports;
    private final Clock clock;
    private final OrgRef org;
    private volatile Structure structure;

    public AppContext(Path dataDirectory, Repository repository, StructureStore structures, Structure structure,
                      AuthService auth, SessionService sessions, Crypto crypto, UiPreferences preferences, OrgRef org,
                      Clock clock, dev.yooproject.storage.BlobStore storage) {
        this.dataDirectory = dataDirectory;
        this.repository = repository;
        this.structures = structures;
        this.structure = structure;
        this.auth = auth;
        this.sessions = sessions;
        this.storage = storage;
        this.leave = new dev.yooproject.service.LeaveService(repository,
                new dev.yooproject.storage.LeaveStore(repository.vault()), auth::users, clock);
        this.crypto = crypto;
        this.preferences = preferences;
        this.org = org;
        this.clock = clock;
        this.reports = new ReportService(clock);
    }

    Path dataDirectory() {
        return dataDirectory;
    }

    Repository repository() {
        return repository;
    }

    AuthService auth() {
        return auth;
    }

    dev.yooproject.service.LeaveService leave() {
        return leave;
    }

    /** "sqlite" or "files". */
    String storageKind() {
        return storage.kind();
    }

    /** Flushes and closes the database; called last on exit. */
    void closeStorage() {
        try {
            storage.close();
        } catch (java.io.IOException e) {
            LOG.log(Level.WARNING, "Storage not closed cleanly", e);
        }
    }

    SessionService sessions() {
        return sessions;
    }

    Crypto crypto() {
        return crypto;
    }

    UiPreferences preferences() {
        return preferences;
    }

    ReportService reports() {
        return reports;
    }

    Clock clock() {
        return clock;
    }

    OrgSettings org() {
        return org.get();
    }

    Structure structure() {
        return structure;
    }

    synchronized void updateOrg(OrgSettings next) throws IOException {
        repository.saveOrg(next);
        org.set(next);
    }

    synchronized void updateStructure(Structure next) throws IOException {
        structures.save(next);
        structure = next;
    }

    /**
     * Reads every account and adds up project time. The person signed in right now is taken from a snapshot
     * made on the event thread, so unsaved edits count too. Safe to call in the background.
     */
    ProjectBudgets.Report budgetReport(User liveUser, dev.yooproject.storage.AccountData liveData) {
        var accounts = new ArrayList<ProjectBudgets.Account>();
        var unreadable = new ArrayList<String>();
        for (var user : auth.users()) {
            try {
                var data = liveUser != null && liveData != null && user.id().equals(liveUser.id())
                        ? liveData : repository.loadAccount(user.id());
                accounts.add(new ProjectBudgets.Account(user, data));
            } catch (StorageException e) {
                LOG.log(Level.WARNING, "Account of " + user.email() + " skipped in budget report", e);
                unreadable.add(user.displayName());
            }
        }
        return ProjectBudgets.compute(structure, accounts, unreadable, LocalDateTime.now(clock));
    }
}
