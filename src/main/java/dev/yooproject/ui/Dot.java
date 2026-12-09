package dev.yooproject.ui;

import javax.swing.Icon;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.geom.Ellipse2D;

record Dot(Color color, int size) implements Icon {

    @Override
    public void paintIcon(Component c, Graphics graphics, int x, int y) {
        var g = Theme.smooth(graphics);
        try {
            g.setColor(color);
            g.fill(new Ellipse2D.Float(x, y, size, size));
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
