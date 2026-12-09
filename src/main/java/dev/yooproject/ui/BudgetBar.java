package dev.yooproject.ui;

import dev.yooproject.service.ProjectBudgets;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;

/** Horizontal budget meter: green up to 80 %, amber up to 100 %, red beyond, with a tick at 80 %. */
final class BudgetBar extends JComponent {

    private double ratio = -1;
    private int height;

    BudgetBar(int height) {
        this.height = height;
        setOpaque(false);
    }

    void set(double value) {
        if (value != ratio) {
            ratio = value;
            repaint();
        }
    }

    static Color colorFor(double ratio) {
        if (ratio < 0) {
            return Theme.TEXT_DISABLED;
        }
        return ratio >= 1 ? Theme.NEGATIVE : ratio >= ProjectBudgets.WARNING_RATIO ? Theme.WARNING : Theme.POSITIVE;
    }

    static void paint(java.awt.Graphics2D g, float x, float y, float width, float h, double ratio) {
        var track = new RoundRectangle2D.Float(x, y, width, h, h, h);
        g.setColor(Theme.alpha(Theme.STROKE_STRONG, 110));
        g.fill(track);
        if (ratio < 0) {
            return;
        }
        float filled = (float) Math.min(1.0, ratio) * width;
        if (filled > 0) {
            g.setColor(colorFor(ratio));
            g.fill(new RoundRectangle2D.Float(x, y, Math.max(h, filled), h, h, h));
        }
        float tick = x + (float) (width * ProjectBudgets.WARNING_RATIO);
        g.setColor(Theme.alpha(Theme.SURFACE, 220));
        g.setStroke(new java.awt.BasicStroke(1.5f));
        g.draw(new Line2D.Float(tick, y, tick, y + h));
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(120, height);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            paint(g, 0, (getHeight() - height) / 2f, getWidth(), height, ratio);
        } finally {
            g.dispose();
        }
    }
}
