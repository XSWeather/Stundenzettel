package dev.yooproject.ui;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class NavigationRail extends JComponent {

    record Item(String id, Glyph.Kind glyph, String label, boolean footer) {
    }

    private static final int ITEM_HEIGHT = 40;
    private static final int TOP = 8;
    private static final int WIDTH = 220;

    private final List<Item> items = new ArrayList<>();
    private final Consumer<Item> onSelect;
    private Item selected;
    private Item hover;
    private Item pressed;
    private double indicatorY = -1;
    private double indicatorHeight = 16;
    private Animator.Animation animation;

    NavigationRail(Consumer<Item> onSelect) {
        this.onSelect = onSelect;
        setOpaque(false);
        setFocusable(true);
        var mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                setHover(itemAt(e.getY()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                setHover(null);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                pressed = itemAt(e.getY());
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                var item = itemAt(e.getY());
                if (item != null && item == pressed) {
                    activate(item);
                }
                pressed = null;
                repaint();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                int index = items.indexOf(selected);
                if (e.getKeyCode() == KeyEvent.VK_DOWN && index < items.size() - 1) {
                    activate(items.get(index + 1));
                } else if (e.getKeyCode() == KeyEvent.VK_UP && index > 0) {
                    activate(items.get(index - 1));
                }
            }
        });
    }

    void add(Item item) {
        items.add(item);
        repaint();
    }

    void select(String id) {
        items.stream().filter(i -> i.id().equals(id)).findFirst().ifPresent(item -> move(item, false));
    }

    private void activate(Item item) {
        if (item.footer()) {
            onSelect.accept(item);
            return;
        }
        if (item != selected) {
            move(item, true);
            onSelect.accept(item);
        }
    }

    private void move(Item item, boolean animate) {
        selected = item;
        double target = y(item) + (ITEM_HEIGHT - 16) / 2.0;
        if (animation != null) {
            animation.cancel();
        }
        if (!animate || indicatorY < 0 || !isShowing()) {
            indicatorY = target;
            repaint();
            return;
        }
        double from = indicatorY;
        animation = Animator.run(260, Animator.DECELERATE, t -> {
            indicatorY = from + (target - from) * t;
            indicatorHeight = 16 + 10 * Math.sin(t * Math.PI);
            repaint();
        }, null);
    }

    private void setHover(Item item) {
        if (item != hover) {
            hover = item;
            setCursor(java.awt.Cursor.getDefaultCursor());
            repaint();
        }
    }

    private Item itemAt(int y) {
        for (var item : items) {
            int top = y(item);
            if (y >= top && y < top + ITEM_HEIGHT) {
                return item;
            }
        }
        return null;
    }

    private int y(Item item) {
        if (!item.footer()) {
            int index = 0;
            for (var i : items) {
                if (i == item) {
                    break;
                }
                if (!i.footer()) {
                    index++;
                }
            }
            return TOP + index * (ITEM_HEIGHT + 2);
        }
        int footers = (int) items.stream().filter(Item::footer).count();
        int index = 0;
        for (var i : items) {
            if (i == item) {
                break;
            }
            if (i.footer()) {
                index++;
            }
        }
        return getHeight() - 12 - (footers - index) * (ITEM_HEIGHT + 2);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(WIDTH, 300);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            for (var item : items) {
                int top = y(item);
                var shape = new RoundRectangle2D.Float(8, top, getWidth() - 16, ITEM_HEIGHT, 10, 10);
                if (item == selected) {
                    g.setColor(Theme.SURFACE);
                    g.fill(shape);
                    g.setColor(Theme.STROKE);
                    g.draw(shape);
                } else if (item == pressed) {
                    g.setColor(Theme.PRESSED);
                    g.fill(shape);
                } else if (item == hover) {
                    g.setColor(Theme.alpha(Theme.SURFACE, 150));
                    g.fill(shape);
                }
                var color = item == selected ? Theme.TEXT : Theme.TEXT_SECONDARY;
                new Glyph(item.glyph(), 16, color).paintIcon(this, g, 24, top + (ITEM_HEIGHT - 16) / 2);
                g.setFont(item == selected ? Theme.BODY_STRONG : Theme.BODY);
                g.setColor(color);
                var fm = g.getFontMetrics();
                g.drawString(Theme.fit(item.label(), fm, getWidth() - 72), 52, top + (ITEM_HEIGHT - fm.getHeight()) / 2 + fm.getAscent());
            }
            if (selected != null && indicatorY >= 0) {
                g.setColor(Theme.ACCENT);
                double y = indicatorY + (16 - indicatorHeight) / 2;
                g.fill(new RoundRectangle2D.Double(10, y, 3, indicatorHeight, 3, 3));
            }
        } finally {
            g.dispose();
        }
    }
}
