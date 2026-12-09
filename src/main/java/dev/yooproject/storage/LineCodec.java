package dev.yooproject.storage;

import java.util.ArrayList;
import java.util.List;

final class LineCodec {

    private static final char SEPARATOR = ';';
    private static final char ESCAPE = '\\';

    private LineCodec() {
    }

    static String join(String... fields) {
        var out = new StringBuilder(96);
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                out.append(SEPARATOR);
            }
            var field = fields[i];
            for (int j = 0; j < field.length(); j++) {
                char c = field.charAt(j);
                switch (c) {
                    case SEPARATOR, ESCAPE -> out.append(ESCAPE).append(c);
                    case '\n' -> out.append(ESCAPE).append('n');
                    case '\r' -> out.append(ESCAPE).append('r');
                    default -> out.append(c);
                }
            }
        }
        return out.toString();
    }

    static List<String> split(String line) {
        var fields = new ArrayList<String>(8);
        var current = new StringBuilder(32);
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == ESCAPE && i + 1 < line.length()) {
                char next = line.charAt(++i);
                current.append(switch (next) {
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    default -> next;
                });
            } else if (c == SEPARATOR) {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString());
        return fields;
    }
}
