package dev.yooproject.ui;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import javax.swing.JRootPane;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

final class Toaster {

    private static final int WIDTH = 360;
    private static final int MARGIN = 20;
    private static final int GAP = 10;
    private static final int MAX = 4;

    private final JLayeredPane layer;
    private final List<Toast> toasts = new ArrayList<>();

    Toaster(JRootPane root) {
        this.layer = root.getLayeredPane();
        root.putClientProperty(Toaster.class, this);
        layer.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                arrange(false);
            }
        });
    }

    void show(Dialogs.Tone tone, String title, String message) {
        if (toasts.size() >= MAX) {
            toasts.getFirst().dismiss();
        }
        var toast = new Toast(tone, title, message);
        toasts.add(toast);
        layer.add(toast, JLayeredPane.POPUP_LAYER);
        arrange(true);
        toast.enter();
    }

    private void arrange(boolean animate) {
        int y = layer.getHeight() - MARGIN;
        for (int i = toasts.size() - 1; i >= 0; i--) {
            var toast = toasts.get(i);
            var size = toast.getPreferredSize();
            y -= size.height;
            toast.target(layer.getWidth() - MARGIN - WIDTH, y, size.height, animate);
            y -= GAP;
        }
    }

    private final class Toast extends JComponent {
        private final Dialogs.Tone tone;
        private final String title;
        private final String message;
        private final Timer timer;
        private float progress;
        private int baseX;
        private int targetY;
        private boolean leaving;

        Toast(Dialogs.Tone tone, String title, String message) {
            this.tone = tone;
            this.title = title;
            this.message = message == null ? "" : message;
            this.timer = new Timer(tone == Dialogs.Tone.ERROR ? 9000 : 5500, e -> dismiss());
            timer.setRepeats(false);
            setOpaque(false);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    dismiss();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    timer.stop();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    if (!leaving) {
                        timer.restart();
                    }
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            var fm = getFontMetrics(Theme.CAPTION);
            int lines = message.isEmpty() ? 0 : Math.min(3, (fm.stringWidth(message) / (WIDTH - 70)) + 1);
            return new Dimension(WIDTH, 52 + lines * fm.getHeight());
        }

        void target(int x, int y, int height, boolean animate) {
            baseX = x;
            int fromY = getY() == 0 ? y : getY();
            targetY = y;
            if (!animate || getY() == 0) {
                setBounds(offsetX(), y, WIDTH, height);
                return;
            }
            Animator.run(200, Animator.DECELERATE, t -> setBounds(offsetX(), (int) (fromY + (targetY - fromY) * t), WIDTH, height), null);
        }

        private int offsetX() {
            return baseX + Math.round((1 - progress) * 40);
        }

        void enter() {
            Animator.run(260, Animator.DECELERATE, t -> {
                progress = (float) t;
                setLocation(offsetX(), getY());
                repaint();
            }, timer::start);
        }

        void dismiss() {
            if (leaving) {
                return;
            }
            leaving = true;
            timer.stop();
            Animator.run(180, Animator.EASE_OUT, t -> {
                progress = (float) (1 - t);
                setLocation(offsetX(), getY());
                repaint();
            }, () -> {
                layer.remove(this);
                layer.repaint();
                toasts.remove(this);
                arrange(true);
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                g.setComposite(java.awt.AlphaComposite.SrcOver.derive(Math.max(0f, Math.min(1f, progress))));
                for (int i = 4; i >= 1; i--) {
                    g.setColor(Theme.alpha(Theme.SCRIM, 6 * (5 - i)));
                    g.fill(new RoundRectangle2D.Float(i / 2f, i, getWidth() - i, getHeight() - i, 14, 14));
                }
                var shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 4f, 12, 12);
                g.setColor(Theme.SURFACE);
                g.fill(shape);
                g.setColor(Theme.STROKE_STRONG);
                g.draw(shape);
                var color = Dialogs.toneColor(tone);
                new Glyph(Dialogs.toneGlyph(tone), 18, color).paintIcon(this, g, 16, 16);
                g.setFont(Theme.BODY_STRONG);
                g.setColor(Theme.TEXT);
                var fm = g.getFontMetrics();
                g.drawString(Theme.fit(title, fm, WIDTH - 66), 46, 16 + fm.getAscent() - 1);
                if (!message.isEmpty()) {
                    g.setFont(Theme.CAPTION);
                    g.setColor(Theme.TEXT_SECONDARY);
                    drawWrapped(g, message, 46, 38, WIDTH - 66);
                }
            } finally {
                g.dispose();
            }
        }

        private void drawWrapped(java.awt.Graphics2D g, String text, int x, int y, int width) {
            var fm = g.getFontMetrics();
            var words = text.split("\\s+");
            var line = new StringBuilder();
            int lines = 0;
            int baseline = y + fm.getAscent();
            for (var word : words) {
                var candidate = line.isEmpty() ? word : line + " " + word;
                if (fm.stringWidth(candidate) > width && !line.isEmpty()) {
                    g.drawString(lines == 2 ? Theme.fit(line + " " + word + "…", fm, width) : line.toString(), x, baseline);
                    if (++lines == 3) {
                        return;
                    }
                    baseline += fm.getHeight();
                    line.setLength(0);
                    line.append(word);
                } else {
                    line.setLength(0);
                    line.append(candidate);
                }
            }
            if (!line.isEmpty()) {
                g.drawString(Theme.fit(line.toString(), fm, width), x, baseline);
            }
        }
    }
}
