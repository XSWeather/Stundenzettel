package dev.yooproject.ui;

import java.awt.Color;

public enum Accent {
    CLAY(new Color(0xC2603F)),
    OCEAN(new Color(0x2F6FB3)),
    FOREST(new Color(0x3D7A55)),
    PLUM(new Color(0x7E5AA6)),
    GRAPHITE(new Color(0x3F3E3A));

    private final Color color;

    Accent(Color color) {
        this.color = color;
    }

    public Color color() {
        return color;
    }

    public static Accent parse(String name) {
        for (var accent : values()) {
            if (accent.name().equalsIgnoreCase(name)) {
                return accent;
            }
        }
        return CLAY;
    }
}
