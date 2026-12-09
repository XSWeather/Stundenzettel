package dev.yooproject.model;

/**
 * Cleans free text that users type in, before it reaches the model.
 *
 * <p>Swing renders any label text starting with {@code <html>} as HTML, which can load remote images
 * or fake parts of the interface. Bidirectional override characters can make a name look different
 * from what it is. Control characters break the line-based storage format. All of that is removed here,
 * once, so no screen has to remember it.</p>
 */
public final class Text {

    private static final char NEUTRALIZER = '​';

    private Text() {
    }

    /** Single-line text: tabs and line breaks become spaces. */
    public static String plain(String value, int max) {
        return clean(value, max, false);
    }

    /** Multi-line text: line breaks are kept, other control characters removed. */
    public static String multiline(String value, int max) {
        return clean(value, max, true);
    }

    /** Escapes text for use inside a Swing HTML label. */
    public static String html(String value) {
        if (value == null) {
            return "";
        }
        var out = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                case '\n' -> out.append("<br>");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    private static String clean(String value, int max, boolean keepNewlines) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        var out = new StringBuilder(Math.min(value.length(), max + 8));
        value.codePoints().forEach(cp -> {
            if (cp == '\n' && keepNewlines) {
                out.append('\n');
            } else if (cp == '\t' || cp == '\n' || cp == '\r') {
                out.append(' ');
            } else if (!Character.isISOControl(cp) && !isBidiControl(cp) && cp != 0xFEFF
                    && Character.getType(cp) != Character.PRIVATE_USE && Character.getType(cp) != Character.SURROGATE) {
                out.appendCodePoint(cp);
            }
        });
        var text = out.toString().strip();
        if (keepNewlines) {
            text = text.replaceAll("\n{3,}", "\n\n");
        }
        if (text.length() > max) {
            int end = max;
            if (Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            text = text.substring(0, end).strip();
        }
        if (text.length() >= 5 && text.regionMatches(true, 0, "<html", 0, 5)) {
            text = NEUTRALIZER + text;
        }
        return text;
    }

    private static boolean isBidiControl(int cp) {
        return (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069) || cp == 0x200E || cp == 0x200F
                || cp == 0x061C;
    }
}
