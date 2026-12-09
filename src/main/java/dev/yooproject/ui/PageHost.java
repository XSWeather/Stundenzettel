package dev.yooproject.ui;

import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;

final class PageHost extends JPanel {

    private float progress = 1f;
    private int offset = 14;
    private boolean horizontal;
    private Animator.Animation animation;
    private JComponent current;

    PageHost() {
        super(new BorderLayout());
        setOpaque(false);
    }

    JComponent current() {
        return current;
    }

    void show(JComponent page, int direction) {
        if (page == current) {
            return;
        }
        if (current != null) {
            remove(current);
        }
        current = page;
        add(page, BorderLayout.CENTER);
        revalidate();
        horizontal = direction != 0;
        offset = horizontal ? 28 * direction : 14;
        if (animation != null) {
            animation.cancel();
        }
        animation = Animator.run(240, Animator.DECELERATE, t -> {
            progress = (float) t;
            repaint();
        }, () -> {
            progress = 1f;
            repaint();
        });
    }

    @Override
    protected void paintChildren(Graphics graphics) {
        if (progress >= 1f) {
            super.paintChildren(graphics);
            return;
        }
        var g = (Graphics2D) graphics.create();
        try {
            g.setComposite(AlphaComposite.SrcOver.derive(Math.max(0f, progress)));
            float shift = (1 - progress) * offset;
            g.translate(horizontal ? shift : 0, horizontal ? 0 : shift);
            super.paintChildren(g);
        } finally {
            g.dispose();
        }
    }
}
