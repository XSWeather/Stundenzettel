package dev.yooproject.storage;

import dev.yooproject.i18n.Language;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.logging.Logger;

public final class UiPreferences {

    private static final Logger LOG = Logger.getLogger(UiPreferences.class.getName());

    private final Path file;
    private final Properties properties = new Properties();

    public UiPreferences(Path directory) {
        this.file = directory.resolve("ui.properties");
        if (Files.exists(file)) {
            try (var reader = Files.newBufferedReader(file)) {
                properties.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                LOG.warning(() -> "ui.properties ignored: " + e.getMessage());
            }
        }
    }

    public Language language() {
        var value = properties.getProperty("language");
        return value == null ? Language.system() : Language.parse(value);
    }

    public void language(Language language) {
        set("language", language.name());
    }

    public String accent() {
        return properties.getProperty("accent", "");
    }

    public void accent(String name) {
        set("accent", name);
    }

    public String lastEmail() {
        return properties.getProperty("lastEmail", "");
    }

    public void lastEmail(String email) {
        set("lastEmail", email);
    }

    /** E-mail addresses that signed in on this computer, most recent first (at most four). */
    public java.util.List<String> recentEmails() {
        var value = properties.getProperty("recentEmails", "");
        return value.isBlank() ? java.util.List.of()
                : java.util.Arrays.stream(value.split(",")).map(String::strip).filter(s -> !s.isEmpty()).limit(4).toList();
    }

    public void rememberRecent(String email) {
        var next = new java.util.ArrayList<String>();
        next.add(email);
        recentEmails().stream().filter(e -> !e.equalsIgnoreCase(email)).limit(3).forEach(next::add);
        set("recentEmails", String.join(",", next));
    }

    public void forgetRecent(String email) {
        set("recentEmails", String.join(",", recentEmails().stream().filter(e -> !e.equalsIgnoreCase(email)).toList()));
    }

    public boolean rememberMe() {
        return !"false".equals(properties.getProperty("rememberMe"));
    }

    public void rememberMe(boolean value) {
        set("rememberMe", Boolean.toString(value));
    }

    public boolean compactSidebar() {
        return "true".equals(properties.getProperty("compactSidebar"));
    }

    public void compactSidebar(boolean value) {
        set("compactSidebar", Boolean.toString(value));
    }

    private void set(String key, String value) {
        properties.setProperty(key, value);
        try {
            Files.createDirectories(file.getParent());
            try (var writer = Files.newBufferedWriter(file)) {
                properties.store(writer, null);
            }
        } catch (IOException e) {
            LOG.warning(() -> "ui.properties not saved: " + e.getMessage());
        }
    }
}
