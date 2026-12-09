package dev.yooproject.ui;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JScrollBar;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.awt.geom.RoundRectangle2D;

public final class FluentScrollBarUI extends BasicScrollBarUI {

    private static final int THICKNESS = 10;

    public static ComponentUI createUI(JComponent c) {
        return new FluentScrollBarUI();
    }

    @Override
    protected void installDefaults() {
        super.installDefaults();
        scrollbar.setOpaque(false);
        scrollbar.setUnitIncrement(16);
    }

    @Override
    public Dimension getPreferredSize(JComponent c) {
        return scrollbar.getOrientation() == JScrollBar.VERTICAL ? new Dimension(THICKNESS, 48) : new Dimension(48, THICKNESS);
    }

    @Override
    protected JButton createDecreaseButton(int orientation) {
        return zeroButton();
    }

    @Override
    protected JButton createIncreaseButton(int orientation) {
        return zeroButton();
    }

    private static JButton zeroButton() {
        var button = new JButton();
        var zero = new Dimension(0, 0);
        button.setPreferredSize(zero);
        button.setMinimumSize(zero);
        button.setMaximumSize(zero);
        button.setFocusable(false);
        return button;
    }

    @Override
    protected void paintTrack(Graphics g, JComponent c, Rectangle bounds) {
    }

    @Override
    protected void paintThumb(Graphics graphics, JComponent c, Rectangle bounds) {
        if (bounds.isEmpty() || !scrollbar.isEnabled()) {
            return;
        }
        var g = Theme.smooth(graphics);
        try {
            boolean active = isThumbRollover() || isDragging;
            float inset = active ? 2f : 3f;
            boolean vertical = scrollbar.getOrientation() == JScrollBar.VERTICAL;
            float w = vertical ? bounds.width - inset * 2 : bounds.width - 4;
            float h = vertical ? bounds.height - 4 : bounds.height - inset * 2;
            float x = bounds.x + (vertical ? inset : 2);
            float y = bounds.y + (vertical ? 2 : inset);
            float arc = Math.min(w, h);
            g.setColor(active ? Theme.TEXT_SECONDARY : Theme.STROKE_STRONG);
            g.fill(new RoundRectangle2D.Float(x, y, w, h, arc, arc));
        } finally {
            g.dispose();
        }
    }

    @Override
    protected void setThumbRollover(boolean active) {
        super.setThumbRollover(active);
        scrollbar.repaint();
    }
}
