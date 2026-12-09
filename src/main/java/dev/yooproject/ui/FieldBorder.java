package dev.yooproject.ui;

import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.border.AbstractBorder;
import javax.swing.plaf.UIResource;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.geom.RoundRectangle2D;

final class FieldBorder extends AbstractBorder implements UIResource {

    private static final float ARC = 8f;
    private static final BasicStroke FOCUS = new BasicStroke(2f);

    @Override
    public void paintBorder(Component c, Graphics graphics, int x, int y, int width, int height) {
        var g = Theme.smooth(graphics);
        try {
            boolean focused = isFocused(c);
            var shape = new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, width - 1f, height - 1f, ARC, ARC);
            g.setColor(!c.isEnabled() ? Theme.STROKE : focused ? Theme.STROKE_STRONG : Theme.STROKE_STRONG);
            g.draw(shape);
            if (focused) {
                g.setClip(x, y + height - 3, width, 3);
                g.setColor(Theme.ACCENT);
                g.setStroke(FOCUS);
                g.draw(new RoundRectangle2D.Float(x + 1f, y + 1f, width - 2f, height - 2f, ARC, ARC));
            }
        } finally {
            g.dispose();
        }
    }

    private static boolean isFocused(Component c) {
        var owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getPermanentFocusOwner();
        if (owner == null) {
            return false;
        }
        if (owner == c) {
            return true;
        }
        return (c instanceof JSpinner || c instanceof JScrollPane || c instanceof javax.swing.JComboBox || c instanceof PasswordInput)
                && javax.swing.SwingUtilities.isDescendingFrom(owner, c);
    }

    @Override
    public Insets getBorderInsets(Component c) {
        return getBorderInsets(c, new Insets(0, 0, 0, 0));
    }

    @Override
    public Insets getBorderInsets(Component c, Insets insets) {
        if (c instanceof JSpinner || c instanceof javax.swing.JComboBox || c instanceof PasswordInput) {
            insets.set(2, 2, 2, 2);
        } else if (c instanceof JComponent) {
            insets.set(7, 10, 7, 10);
        }
        return insets;
    }
}
