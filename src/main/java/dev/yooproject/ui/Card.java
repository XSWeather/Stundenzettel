package dev.yooproject.ui;

import javax.swing.JPanel;
import javax.swing.border.EmptyBorder;
import java.awt.Graphics;
import java.awt.LayoutManager;
import java.awt.geom.RoundRectangle2D;

class Card extends JPanel {

    private static final float ARC = 16f;

    Card(LayoutManager layout) {
        super(layout);
        setOpaque(false);
        setBorder(new EmptyBorder(18, 18, 18, 18));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            var shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, ARC, ARC);
            g.setColor(Theme.SURFACE);
            g.fill(shape);
            g.setColor(Theme.STROKE);
            g.draw(shape);
        } finally {
            g.dispose();
        }
    }
}
