package dev.yooproject.ui;

import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.plaf.UIResource;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

final class CheckIcon implements Icon, UIResource {

    private static final int SIZE = 18;
    private static final BasicStroke MARK = new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    @Override
    public void paintIcon(Component c, Graphics graphics, int x, int y) {
        var g = Theme.smooth(graphics);
        try {
            var model = c instanceof AbstractButton b ? b.getModel() : null;
            boolean selected = model != null && model.isSelected();
            boolean enabled = c.isEnabled();
            boolean hover = model != null && model.isRollover();
            var box = new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, SIZE - 1f, SIZE - 1f, 6f, 6f);
            if (selected) {
                g.setColor(!enabled ? Theme.ACCENT_DISABLED : hover ? Theme.ACCENT_HOVER : Theme.ACCENT);
                g.fill(box);
                var mark = new Path2D.Float();
                mark.moveTo(x + 4.5f, y + 9.5f);
                mark.lineTo(x + 7.8f, y + 12.6f);
                mark.lineTo(x + 13.5f, y + 5.8f);
                g.setColor(Color.WHITE);
                g.setStroke(MARK);
                g.draw(mark);
            } else {
                g.setColor(hover && enabled ? Theme.HOVER : Theme.SURFACE);
                g.fill(box);
                g.setColor(enabled ? Theme.TEXT_SECONDARY : Theme.TEXT_DISABLED);
                g.draw(box);
            }
        } finally {
            g.dispose();
        }
    }

    @Override
    public int getIconWidth() {
        return SIZE;
    }

    @Override
    public int getIconHeight() {
        return SIZE;
    }
}
