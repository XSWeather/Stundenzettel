package dev.yooproject.ui;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/** Opens a web address in the default browser, with fallbacks for desktops where AWT cannot. */
final class Browser {

    private static final Logger LOG = Logger.getLogger(Browser.class.getName());

    private Browser() {
    }

    static boolean open(URI uri) {
        var scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !(scheme.equals("http") && "127.0.0.1".equals(uri.getHost()))) {
            return false;
        }
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri);
                return true;
            }
        } catch (IOException | RuntimeException e) {
            LOG.fine(() -> "Desktop.browse failed: " + e.getMessage());
        }
        var os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<String> command = os.contains("win") ? List.of("rundll32", "url.dll,FileProtocolHandler", uri.toString())
                : os.contains("mac") ? List.of("open", uri.toString()) : List.of("xdg-open", uri.toString());
        try {
            new ProcessBuilder(command).redirectErrorStream(true).start();
            return true;
        } catch (IOException e) {
            LOG.warning(() -> "No browser could be started: " + e.getMessage());
            return false;
        }
    }
}
