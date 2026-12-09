package dev.yooproject.ui;

import javax.swing.JComponent;
import java.awt.Graphics;
import java.awt.event.MouseAdapter;

final class Scrim extends JComponent {

    private float alpha;
    private int depth;
    private Animator.Animation animation;

    Scrim() {
        setOpaque(false);
        var blocker = new MouseAdapter() {
        };
        addMouseListener(blocker);
        addMouseMotionListener(blocker);
        addMouseWheelListener(blocker);
    }

    void dim(boolean visible) {
        depth = Math.max(0, depth + (visible ? 1 : -1));
        boolean on = depth > 0;
        if (animation != null) {
            animation.cancel();
        }
        float from = alpha;
        float to = on ? 0.32f : 0f;
        if (on) {
            setVisible(true);
        }
        animation = Animator.run(on ? 180 : 140, Animator.EASE_OUT, t -> {
            alpha = (float) (from + (to - from) * t);
            repaint();
        }, () -> setVisible(depth > 0));
    }

    @Override
    protected void paintComponent(Graphics g) {
        g.setColor(Theme.alpha(Theme.SCRIM, Math.round(alpha * 255)));
        g.fillRect(0, 0, getWidth(), getHeight());
    }
}
