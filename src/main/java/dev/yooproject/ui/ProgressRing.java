package dev.yooproject.ui;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.geom.Arc2D;

final class ProgressRing extends JComponent {

    private final Timer timer = new Timer(16, e -> repaint());
    private final int diameter;
    private Color color = Theme.ACCENT;
    private long started;

    ProgressRing(int diameter) {
        this.diameter = diameter;
        setOpaque(false);
        setVisible(false);
    }

    void setColor(Color color) {
        this.color = color;
    }

    void spin(boolean active) {
        if (active) {
            started = System.nanoTime();
            setVisible(true);
            timer.start();
        } else {
            timer.stop();
            setVisible(false);
        }
    }

    @Override
    public void removeNotify() {
        timer.stop();
        super.removeNotify();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(diameter, diameter);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            double t = (System.nanoTime() - started) / 1e9;
            double rotation = (t * 360 * 0.9) % 360;
            double sweep = 40 + 220 * (0.5 + 0.5 * Math.sin(t * Math.PI * 1.1));
            float stroke = Math.max(2f, diameter / 9f);
            float inset = stroke / 2f + 1;
            g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(color);
            float x = (getWidth() - diameter) / 2f + inset;
            float y = (getHeight() - diameter) / 2f + inset;
            float d = diameter - inset * 2;
            g.draw(new Arc2D.Double(x, y, d, d, -rotation, -sweep, Arc2D.OPEN));
        } finally {
            g.dispose();
        }
    }
}
