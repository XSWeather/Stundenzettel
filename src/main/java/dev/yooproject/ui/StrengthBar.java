package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.geom.RoundRectangle2D;

final class StrengthBar extends JComponent {

    private int score;
    private double shown;
    private Animator.Animation animation;

    StrengthBar() {
        setOpaque(false);
    }

    void setScore(int next) {
        if (next == score) {
            return;
        }
        score = next;
        if (animation != null) {
            animation.cancel();
        }
        double from = shown;
        animation = Animator.run(220, Animator.EASE_OUT, t -> {
            shown = from + (next - from) * t;
            repaint();
        }, null);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(200, 22);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            float segment = (getWidth() - 3 * 4f) / 4f;
            var color = color(score);
            for (int i = 0; i < 4; i++) {
                double fill = Math.max(0, Math.min(1, shown - i));
                float x = i * (segment + 4);
                g.setColor(Theme.STROKE);
                g.fill(new RoundRectangle2D.Float(x, 2, segment, 4, 4, 4));
                if (fill > 0) {
                    g.setColor(color);
                    g.fill(new RoundRectangle2D.Float(x, 2, (float) (segment * fill), 4, 4, 4));
                }
            }
            if (score > 0) {
                g.setFont(Theme.CAPTION);
                g.setColor(Theme.TEXT_SECONDARY);
                g.drawString(I18n.t("password.strength." + score), 0, 20);
            }
        } finally {
            g.dispose();
        }
    }

    private static Color color(int score) {
        return switch (score) {
            case 1 -> Theme.NEGATIVE;
            case 2 -> Theme.WARNING;
            case 3 -> new Color(0x6E8B2F);
            default -> Theme.POSITIVE;
        };
    }
}
