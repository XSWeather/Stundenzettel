package dev.yooproject.model;

import java.time.Duration;
import java.util.Locale;

public final class Durations {

    private static final char MINUS = '−';

    private Durations() {
    }

    public static String format(Duration duration) {
        return format(duration.toMinutes(), false);
    }

    public static String signed(Duration duration) {
        return format(duration.toMinutes(), true);
    }

    public static String clock(Duration duration) {
        long seconds = Math.max(0, duration.toSeconds());
        var out = new StringBuilder(8);
        out.append(seconds / 3600).append(':');
        pad(out, seconds / 60 % 60).append(':');
        return pad(out, seconds % 60).toString();
    }

    public static String decimal(Duration duration) {
        return String.format(Locale.GERMANY, "%.2f", duration.toMinutes() / 60.0);
    }

    private static String format(long minutes, boolean withSign) {
        var out = new StringBuilder(8);
        if (minutes < 0) {
            out.append(MINUS);
        } else if (withSign && minutes > 0) {
            out.append('+');
        }
        long abs = Math.abs(minutes);
        out.append(abs / 60).append(':');
        return pad(out, abs % 60).toString();
    }

    private static StringBuilder pad(StringBuilder out, long value) {
        if (value < 10) {
            out.append('0');
        }
        return out.append(value);
    }
}
