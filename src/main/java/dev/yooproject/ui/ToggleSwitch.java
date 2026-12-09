package dev.yooproject.ui;

import javax.swing.JToggleButton;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

final class ToggleSwitch extends JToggleButton {

    private static final int TRACK_W = 40;
    private static final int TRACK_H = 20;

    private double position;
    private Animator.Animation animation;

    ToggleSwitch(boolean selected) {
        super(null, null, selected);
        position = selected ? 1 : 0;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setBorder(new EmptyBorder(2, 2, 2, 2));
        addItemListener(e -> slide());
    }

    private void slide() {
        if (animation != null) {
            animation.cancel();
        }
        double from = position;
        double to = isSelected() ? 1 : 0;
        if (!isShowing()) {
            position = to;
            return;
        }
        animation = Animator.run(170, Animator.EASE_OUT, t -> {
            position = from + (to - from) * t;
            repaint();
        }, null);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(TRACK_W + 4, TRACK_H + 4);
    }

    @Override
    protected void paintComponent(java.awt.Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            float x = 2;
            float y = (getHeight() - TRACK_H) / 2f;
            var track = new RoundRectangle2D.Float(x, y, TRACK_W, TRACK_H, TRACK_H, TRACK_H);
            boolean hover = getModel().isRollover() && isEnabled();
            var on = isEnabled() ? hover ? Theme.ACCENT_HOVER : Theme.ACCENT : Theme.ACCENT_DISABLED;
            var offFill = hover ? Theme.HOVER : Theme.SURFACE;
            g.setColor(Theme.mix(offFill, on, position));
            g.fill(track);
            if (position < 1) {
                g.setColor(Theme.alpha(isEnabled() ? Theme.TEXT_SECONDARY : Theme.TEXT_DISABLED, (int) (255 * (1 - position))));
                g.setStroke(new BasicStroke(1f));
                g.draw(track);
            }
            float knob = 12 + (float) (2 * Math.sin(position * Math.PI));
            float kx = (float) (x + 4 + (TRACK_W - 8 - knob) * position);
            g.setColor(Theme.mix(isEnabled() ? Theme.TEXT_SECONDARY : Theme.TEXT_DISABLED, java.awt.Color.WHITE, position));
            g.fill(new Ellipse2D.Float(kx, y + (TRACK_H - knob) / 2f, knob, knob));
            if (isFocusOwner()) {
                g.setColor(Theme.TEXT);
                g.setStroke(new BasicStroke(1.5f));
                g.draw(new RoundRectangle2D.Float(x - 1.5f, y - 1.5f, TRACK_W + 3, TRACK_H + 3, TRACK_H + 3, TRACK_H + 3));
            }
        } finally {
            g.dispose();
        }
    }
}
