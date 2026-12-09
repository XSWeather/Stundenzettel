package dev.yooproject.ui;

import javax.swing.Icon;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.geom.Ellipse2D;

record Avatar(String initials, int size, Color color) implements Icon {

    private static final Color[] PALETTE = {
            new Color(0xC2603F), new Color(0x2F6FB3), new Color(0x3D7A55), new Color(0x7E5AA6),
            new Color(0xB57A1E), new Color(0x2C7F86), new Color(0x8B4A62)
    };

    static Avatar of(String initials, String seed, int size) {
        return new Avatar(initials, size, PALETTE[Math.floorMod(seed.hashCode(), PALETTE.length)]);
    }

    @Override
    public void paintIcon(Component c, Graphics graphics, int x, int y) {
        var g = Theme.smooth(graphics);
        try {
            g.setColor(Theme.mix(color, Color.WHITE, 0.82));
            g.fill(new Ellipse2D.Float(x, y, size, size));
            g.setFont(Theme.CAPTION_STRONG.deriveFont(size * 0.38f));
            var fm = g.getFontMetrics();
            g.setColor(Theme.mix(color, Color.BLACK, 0.15));
            g.drawString(initials, x + (size - fm.stringWidth(initials)) / 2f,
                    y + (size - fm.getHeight()) / 2f + fm.getAscent());
        } finally {
            g.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return size;
    }

    @Override
    public int getIconHeight() {
        return size;
    }
}
