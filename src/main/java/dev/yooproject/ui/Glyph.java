package dev.yooproject.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

record Glyph(Kind kind, int size, Color color) implements Icon {

    enum Kind {
        CALENDAR, TEAM, AUDIT, SETTINGS, LOGOUT, PLAY, PAUSE, STOP, CLOCK, CHECK, WARNING, INFO, ERROR, LOCK, PENCIL,
        SEND, SHIELD, EYE, EYE_OFF, EXPORT, PRINT, PLUS, USER, FOLDER, WALLET, HISTORY, SEARCH, DEVICE, GLOBE, KEY,
        TREE, SIDEBAR, COMMAND, CHEVRON_RIGHT, TRASH, ARCHIVE, CHART
    }

    Glyph(Kind kind) {
        this(kind, 16, null);
    }

    Glyph(Kind kind, int size) {
        this(kind, size, null);
    }

    @Override
    public void paintIcon(Component c, Graphics graphics, int x, int y) {
        var g = Theme.smooth(graphics);
        try {
            g.translate(x, y);
            float k = size / 16f;
            g.scale(k, k);
            var ink = color != null ? color : c == null || c.isEnabled() ? c == null ? Theme.TEXT : c.getForeground() : Theme.TEXT_DISABLED;
            g.setColor(ink);
            g.setStroke(new BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            draw(g);
        } finally {
            g.dispose();
        }
    }

    private void draw(Graphics2D g) {
        switch (kind) {
            case CALENDAR -> {
                g.draw(new RoundRectangle2D.Float(2, 3, 12, 11, 3, 3));
                g.draw(new Line2D.Float(2, 6.5f, 14, 6.5f));
                g.draw(new Line2D.Float(5.5f, 1.5f, 5.5f, 4));
                g.draw(new Line2D.Float(10.5f, 1.5f, 10.5f, 4));
                g.fill(new Ellipse2D.Float(4.6f, 8.6f, 1.8f, 1.8f));
                g.fill(new Ellipse2D.Float(7.1f, 8.6f, 1.8f, 1.8f));
                g.fill(new Ellipse2D.Float(9.6f, 8.6f, 1.8f, 1.8f));
                g.fill(new Ellipse2D.Float(4.6f, 11.1f, 1.8f, 1.8f));
            }
            case TEAM -> {
                g.draw(new Ellipse2D.Float(3.5f, 2.5f, 5, 5));
                g.draw(new Arc2D.Float(1.5f, 9, 9, 8, 0, 180, Arc2D.OPEN));
                g.draw(new Arc2D.Float(9.5f, 3, 4, 4, -60, 240, Arc2D.OPEN));
                g.draw(new Arc2D.Float(10, 9.5f, 5, 6, 20, 160, Arc2D.OPEN));
            }
            case AUDIT -> {
                g.draw(new RoundRectangle2D.Float(3, 1.5f, 10, 13, 2.5f, 2.5f));
                g.draw(new Line2D.Float(5.5f, 5, 10.5f, 5));
                g.draw(new Line2D.Float(5.5f, 8, 10.5f, 8));
                g.draw(new Line2D.Float(5.5f, 11, 8.5f, 11));
            }
            case SETTINGS -> {
                g.draw(new Ellipse2D.Float(5.5f, 5.5f, 5, 5));
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45);
                    g.draw(new Line2D.Double(8 + Math.cos(a) * 4.6, 8 + Math.sin(a) * 4.6, 8 + Math.cos(a) * 6.4, 8 + Math.sin(a) * 6.4));
                }
                g.draw(new Ellipse2D.Float(3.4f, 3.4f, 9.2f, 9.2f));
            }
            case LOGOUT -> {
                g.draw(path(9, 3, 4, 3, 4, 13, 9, 13));
                g.draw(new Line2D.Float(7, 8, 14, 8));
                g.draw(path(11.5f, 5.5f, 14, 8, 11.5f, 10.5f));
            }
            case PLAY -> g.fill(closed(5, 3, 13, 8, 5, 13));
            case PAUSE -> {
                g.fill(new RoundRectangle2D.Float(4, 3, 3, 10, 1.5f, 1.5f));
                g.fill(new RoundRectangle2D.Float(9, 3, 3, 10, 1.5f, 1.5f));
            }
            case STOP -> g.fill(new RoundRectangle2D.Float(4, 4, 8, 8, 2.5f, 2.5f));
            case CLOCK -> {
                g.draw(new Ellipse2D.Float(2, 2, 12, 12));
                g.draw(path(8, 4.5f, 8, 8, 10.5f, 9.5f));
            }
            case CHECK -> g.draw(path(3, 8.5f, 6.5f, 12, 13, 4.5f));
            case WARNING -> {
                g.draw(closed(8, 2, 14.5f, 13.5f, 1.5f, 13.5f));
                g.draw(new Line2D.Float(8, 6, 8, 9.5f));
                g.fill(new Ellipse2D.Float(7.2f, 11, 1.6f, 1.6f));
            }
            case INFO -> {
                g.draw(new Ellipse2D.Float(2, 2, 12, 12));
                g.draw(new Line2D.Float(8, 7.5f, 8, 11));
                g.fill(new Ellipse2D.Float(7.2f, 4.4f, 1.6f, 1.6f));
            }
            case ERROR -> {
                g.draw(new Ellipse2D.Float(2, 2, 12, 12));
                g.draw(new Line2D.Float(6, 6, 10, 10));
                g.draw(new Line2D.Float(10, 6, 6, 10));
            }
            case LOCK -> {
                g.draw(new RoundRectangle2D.Float(3, 7, 10, 7, 2.5f, 2.5f));
                g.draw(new Arc2D.Float(5, 2.5f, 6, 8, 0, 180, Arc2D.OPEN));
                g.draw(new Line2D.Float(5, 6.5f, 5, 7));
                g.draw(new Line2D.Float(11, 6.5f, 11, 7));
            }
            case PENCIL -> {
                g.draw(closed(3, 13, 3.5f, 10.5f, 11, 3, 13, 5, 5.5f, 12.5f));
                g.draw(new Line2D.Float(9.5f, 4.5f, 11.5f, 6.5f));
            }
            case SEND -> {
                g.draw(closed(2, 7.5f, 14, 2, 9, 14, 7.5f, 9));
                g.draw(new Line2D.Float(7.5f, 9, 14, 2));
            }
            case SHIELD -> {
                g.draw(path(8, 1.8f, 13.5f, 4, 13, 9, 8, 14.2f, 3, 9, 2.5f, 4, 8, 1.8f));
                g.draw(path(5.5f, 8, 7.3f, 9.8f, 10.5f, 6.2f));
            }
            case EYE, EYE_OFF -> {
                var eye = new Path2D.Float();
                eye.moveTo(1.5f, 8);
                eye.quadTo(8, 1, 14.5f, 8);
                eye.quadTo(8, 15, 1.5f, 8);
                g.draw(eye);
                g.draw(new Ellipse2D.Float(6, 6, 4, 4));
                if (kind == Kind.EYE_OFF) {
                    g.draw(new Line2D.Float(3, 13, 13, 3));
                }
            }
            case EXPORT -> {
                g.draw(path(3, 9.5f, 3, 13.5f, 13, 13.5f, 13, 9.5f));
                g.draw(new Line2D.Float(8, 2, 8, 10));
                g.draw(path(5, 5, 8, 2, 11, 5));
            }
            case PRINT -> {
                g.draw(new RoundRectangle2D.Float(2, 6, 12, 6, 2, 2));
                g.draw(path(4.5f, 6, 4.5f, 2, 11.5f, 2, 11.5f, 6));
                g.draw(new RoundRectangle2D.Float(4.5f, 9.5f, 7, 4.5f, 1, 1));
            }
            case PLUS -> {
                g.draw(new Line2D.Float(8, 3, 8, 13));
                g.draw(new Line2D.Float(3, 8, 13, 8));
            }
            case USER -> {
                g.draw(new Ellipse2D.Float(5, 2, 6, 6));
                g.draw(new Arc2D.Float(2.5f, 9, 11, 9, 0, 180, Arc2D.OPEN));
            }
            case FOLDER -> g.draw(closed(1.8f, 4, 1.8f, 13, 14.2f, 13, 14.2f, 5.5f, 8, 5.5f, 6.5f, 3.5f, 2.5f, 3.5f));
            case WALLET -> {
                g.draw(new RoundRectangle2D.Float(1.8f, 4, 12.4f, 9.5f, 2.5f, 2.5f));
                g.draw(path(3.5f, 4, 10.5f, 2, 11.5f, 4));
                g.draw(new RoundRectangle2D.Float(9.5f, 7.2f, 4.7f, 3.2f, 1.5f, 1.5f));
            }
            case HISTORY -> {
                g.draw(new Arc2D.Float(2, 2, 12, 12, 200, 300, Arc2D.OPEN));
                g.draw(path(1.6f, 5, 2.6f, 7.6f, 5.2f, 6.6f));
                g.draw(path(8, 5, 8, 8, 10.2f, 9.6f));
            }
            case SEARCH -> {
                g.draw(new Ellipse2D.Float(2, 2, 8.5f, 8.5f));
                g.draw(new Line2D.Float(9.3f, 9.3f, 14, 14));
            }
            case DEVICE -> {
                g.draw(new RoundRectangle2D.Float(1.8f, 2.5f, 12.4f, 8.5f, 2, 2));
                g.draw(new Line2D.Float(5.5f, 13.8f, 10.5f, 13.8f));
                g.draw(new Line2D.Float(8, 11, 8, 13.8f));
            }
            case GLOBE -> {
                g.draw(new Ellipse2D.Float(2, 2, 12, 12));
                g.draw(new Ellipse2D.Float(5.2f, 2, 5.6f, 12));
                g.draw(new Line2D.Float(2.3f, 8, 13.7f, 8));
            }
            case KEY -> {
                g.draw(new Ellipse2D.Float(2, 5, 6, 6));
                g.draw(path(8, 8, 14, 8, 14, 10.5f));
                g.draw(new Line2D.Float(11.5f, 8, 11.5f, 10));
            }
            case TREE -> {
                g.draw(new RoundRectangle2D.Float(5.5f, 1.8f, 5, 3.6f, 1.2f, 1.2f));
                g.draw(new RoundRectangle2D.Float(1.5f, 10.6f, 5, 3.6f, 1.2f, 1.2f));
                g.draw(new RoundRectangle2D.Float(9.5f, 10.6f, 5, 3.6f, 1.2f, 1.2f));
                g.draw(path(8, 5.4f, 8, 8, 4, 8, 4, 10.6f));
                g.draw(path(8, 8, 12, 8, 12, 10.6f));
            }
            case SIDEBAR -> {
                g.draw(new RoundRectangle2D.Float(1.8f, 2.5f, 12.4f, 11, 2.5f, 2.5f));
                g.draw(new Line2D.Float(6, 2.5f, 6, 13.5f));
            }
            case COMMAND -> {
                g.draw(new RoundRectangle2D.Float(1.8f, 2.5f, 12.4f, 11, 2.5f, 2.5f));
                g.draw(path(4.5f, 6, 6.8f, 8, 4.5f, 10));
                g.draw(new Line2D.Float(8, 10.5f, 11.5f, 10.5f));
            }
            case CHEVRON_RIGHT -> g.draw(path(6, 3.5f, 10.5f, 8, 6, 12.5f));
            case TRASH -> {
                g.draw(new Line2D.Float(2.5f, 4, 13.5f, 4));
                g.draw(path(6, 4, 6, 2, 10, 2, 10, 4));
                g.draw(path(3.8f, 4, 4.6f, 14, 11.4f, 14, 12.2f, 4));
            }
            case ARCHIVE -> {
                g.draw(new RoundRectangle2D.Float(1.8f, 2.5f, 12.4f, 3.5f, 1.2f, 1.2f));
                g.draw(path(2.8f, 6, 2.8f, 13.5f, 13.2f, 13.5f, 13.2f, 6));
                g.draw(new Line2D.Float(6.2f, 8.8f, 9.8f, 8.8f));
            }
            case CHART -> {
                g.draw(path(2, 2, 2, 14, 14, 14));
                g.draw(new Line2D.Float(5.5f, 11, 5.5f, 8));
                g.draw(new Line2D.Float(8.5f, 11, 8.5f, 5));
                g.draw(new Line2D.Float(11.5f, 11, 11.5f, 7));
            }
        }
    }

    private static Path2D path(float... points) {
        var path = new Path2D.Float();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) {
            path.lineTo(points[i], points[i + 1]);
        }
        return path;
    }

    private static Path2D closed(float... points) {
        var path = path(points);
        path.closePath();
        return path;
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
