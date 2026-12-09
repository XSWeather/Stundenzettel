package dev.yooproject.ui;

import dev.yooproject.export.ReportService;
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

public final class AppContext {

    private final Path dataDirectory;
    private final Repository repository;
    private final StructureStore structures;
    private final AuthService auth;
    private final Crypto crypto;
    private final UiPreferences preferences;
    private final ReportService reports;
    private final Clock clock;
    private volatile OrgSettings org;
    private volatile Structure structure;

    public AppContext(Path dataDirectory, Repository repository, StructureStore structures, Structure structure,
                      AuthService auth, Crypto crypto, UiPreferences preferences, OrgSettings org, Clock clock) {
        this.dataDirectory = dataDirectory;
        this.repository = repository;
        this.structures = structures;
        this.structure = structure;
        this.auth = auth;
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
        return org;
    }

    Structure structure() {
        return structure;
    }

    synchronized void updateOrg(OrgSettings next) throws IOException {
        repository.saveOrg(next);
        org = next;
    }

    synchronized void updateStructure(Structure next) throws IOException {
        structures.save(next);
        structure = next;
    }
}
