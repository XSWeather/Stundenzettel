package dev.yooproject.storage;

import java.nio.file.Path;
import java.util.Locale;

public final class AppPaths {

    private static final String NAME = "Stundenzettel";

    private AppPaths() {
    }

    public static Path dataDirectory() {
        var override = System.getProperty("stundenzettel.home");
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        var os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        var home = Path.of(System.getProperty("user.home"));
        if (os.contains("win")) {
            var appData = System.getenv("APPDATA");
            return appData == null || appData.isBlank() ? home.resolve(NAME) : Path.of(appData, NAME);
        }
        if (os.contains("mac")) {
            return home.resolve("Library").resolve("Application Support").resolve(NAME);
        }
        var xdg = System.getenv("XDG_DATA_HOME");
        return (xdg == null || xdg.isBlank() ? home.resolve(".local").resolve("share") : Path.of(xdg))
                .resolve(NAME.toLowerCase(Locale.ROOT));
    }
}
