package dev.yooproject;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.OrgSettings;
import dev.yooproject.security.Crypto;
import dev.yooproject.security.MasterKey;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.service.AuthService;
import dev.yooproject.service.SessionService;
import dev.yooproject.storage.AppPaths;
import dev.yooproject.storage.InstanceLock;
import dev.yooproject.storage.Repository;
import dev.yooproject.storage.SessionStore;
import dev.yooproject.storage.Storage;
import dev.yooproject.storage.StorageException;
import dev.yooproject.storage.StructureStore;
import dev.yooproject.storage.UiPreferences;
import dev.yooproject.storage.Vault;
import dev.yooproject.ui.Accent;
import dev.yooproject.ui.App;
import dev.yooproject.ui.AppContext;
import dev.yooproject.ui.ErrorReporter;
import dev.yooproject.ui.Theme;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class Main {

    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    private Main() {
    }

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        System.setProperty("apple.awt.application.name", "Stundenzettel");
        System.setProperty("apple.awt.application.appearance", "system");
        var directory = AppPaths.dataDirectory();
        if (Boolean.getBoolean("stundenzettel.demo")) {
            try {
                java.nio.file.Files.createDirectories(directory);
                dev.yooproject.demo.DemoData.seed(directory);
            } catch (Exception e) {
                LOG.log(Level.WARNING, "Demo data could not be created", e);
            }
        }
        Logs.setup(directory);
        ErrorReporter.install();
        LOG.info(() -> "Starting, data directory " + directory + ", Java " + Runtime.version());
        SwingUtilities.invokeLater(() -> launch(directory));
    }

    private static void launch(Path directory) {
        var preferences = new UiPreferences(directory);
        I18n.use(preferences.language());
        Theme.apply(Accent.parse(preferences.accent()));
        Theme.install();
        try {
            var lock = InstanceLock.acquire(directory);
            if (lock.isEmpty()) {
                fatal(I18n.t("error.running"), null);
                return;
            }
            var random = new SecureRandom();
            var crypto = new Crypto(MasterKey.loadOrCreate(directory.resolve("key.bin"), random), random);
            var storage = Storage.open(directory, Clock.systemDefaultZone());
            LOG.info(() -> "Storage: " + storage.kind());
            var vault = new Vault(storage, crypto);
            var repository = new Repository(vault);
            var structures = new StructureStore(vault);
            var structure = structures.load();
            var auth = new AuthService(repository, new PasswordHasher(random), random, Clock.systemDefaultZone());
            var org = repository.loadOrg().orElse(null);
            if (org == null) {
                org = OrgSettings.defaults(crypto.token(32));
                repository.saveOrg(org);
            }
            var orgRef = new AppContext.OrgRef(org);
            var sessions = new SessionService(new SessionStore(vault), crypto, Clock.systemDefaultZone(),
                    () -> orgRef.get().security());
            sessions.startup();
            auth.listener(sessions);
            var context = new AppContext(directory, repository, structures, structure, auth, sessions, crypto, preferences,
                    orgRef, Clock.systemDefaultZone(), storage);
            new App(context, lock.get()).start();
        } catch (StorageException e) {
            LOG.log(Level.SEVERE, "Storage unreadable", e);
            fatal(I18n.t(e.getMessage()) + "\n\n" + e.file(), e);
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.SEVERE, "Startup failed", e);
            fatal(I18n.t("error.startup") + "\n\n" + e.getMessage(), e);
        }
    }

    private static void fatal(String message, Throwable cause) {
        JOptionPane.showMessageDialog(null, message, I18n.t("app.name"), JOptionPane.ERROR_MESSAGE);
        System.exit(cause == null ? 0 : 1);
    }
}
