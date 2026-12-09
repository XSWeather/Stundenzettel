package dev.yooproject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

final class Logs {

    private Logs() {
    }

    static void setup(Path directory) {
        System.setProperty("java.util.logging.SimpleFormatter.format", "%1$tF %1$tT %4$-7s %3$s  %5$s%6$s%n");
        var root = Logger.getLogger("");
        root.setLevel(Level.INFO);
        try {
            var logs = directory.resolve("logs");
            Files.createDirectories(logs);
            var handler = new FileHandler(logs.resolve("stundenzettel-%g.log").toString(), 1_000_000, 3, true);
            handler.setEncoding("UTF-8");
            handler.setFormatter(new SimpleFormatter());
            root.addHandler(handler);
        } catch (IOException | SecurityException e) {
            root.warning(() -> "File logging disabled: " + e.getMessage());
        }
    }
}
