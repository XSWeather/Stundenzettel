package dev.yooproject.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.geom.Path2D;

record Chevron(Direction direction, int size) implements Icon {

    enum Direction { LEFT, RIGHT, UP, DOWN }

    private static final BasicStroke STROKE = new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    Chevron(Direction direction) {
        this(direction, 16);
    }

    @Override
    public void paintIcon(Component c, Graphics graphics, int x, int y) {
        var g = Theme.smooth(graphics);
        try {
            g.setColor(c == null || c.isEnabled() ? Theme.TEXT : Theme.TEXT_DISABLED);
            g.setStroke(STROKE);
            float s = size;
            float cx = x + s / 2f;
            float cy = y + s / 2f;
            float a = s * 0.28f;
            float b = s * 0.14f;
            var path = new Path2D.Float();
            switch (direction) {
                case LEFT -> {
                    path.moveTo(cx + b, cy - a);
                    path.lineTo(cx - b, cy);
                    path.lineTo(cx + b, cy + a);
                }
                case RIGHT -> {
                    path.moveTo(cx - b, cy - a);
                    path.lineTo(cx + b, cy);
                    path.lineTo(cx - b, cy + a);
                }
                case UP -> {
                    path.moveTo(cx - a, cy + b);
                    path.lineTo(cx, cy - b);
                    path.lineTo(cx + a, cy + b);
                }
                case DOWN -> {
                    path.moveTo(cx - a, cy - b);
                    path.lineTo(cx, cy + b);
                    path.lineTo(cx + a, cy - b);
                }
            }
            g.draw(path);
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
