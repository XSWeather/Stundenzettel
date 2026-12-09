package dev.yooproject.ui;

import javax.accessibility.Accessible;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Vertical navigation: sections with headers, items with icon, label, shortcut hint and badge, footer items
 * pinned to the bottom, a compact icon-only mode, smooth hover and selection animation, and full keyboard
 * use (arrows, Home/End, Enter/Space) with a visible focus ring.
 */
final class NavigationRail extends JComponent implements Accessible {

    record Item(String id, Glyph.Kind glyph, String label, boolean footer, String hint) {

        Item(String id, Glyph.Kind glyph, String label, boolean footer) {
            this(id, glyph, label, footer, "");
        }
    }

    /** Small marker on the right of an item: a count, a running time, or just a coloured dot. */
    record Badge(String text, Color color) {
    }

    private record Row(Item item, String section) {

        boolean isSection() {
            return item == null;
        }
    }

    private static final int ITEM_HEIGHT = 38;
    private static final int SECTION_HEIGHT = 30;
    private static final int GAP = 2;
    private static final int TOP = 6;
    private static final int WIDTH = 220;
    private static final int COMPACT_WIDTH = 64;

    private final List<Row> rows = new ArrayList<>();
    private final Map<String, Badge> badges = new HashMap<>();
    private final Map<Item, Float> hoverLevel = new HashMap<>();
    private final Consumer<Item> onSelect;
    private Item selected;
    private Item hover;
    private Item pressed;
    private Item focused;
    private boolean focusVisible;
    private boolean compact;
    private double indicatorY = -1;
    private double indicatorHeight = 16;
    private Animator.Animation animation;
    private Animator.Animation hoverAnimation;

    NavigationRail(Consumer<Item> onSelect) {
        this.onSelect = onSelect;
        setOpaque(false);
        setFocusable(true);
        setToolTipText("");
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
                focusVisible = false;
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                var item = itemAt(e.getY());
                if (item != null && item == pressed) {
                    focused = item;
                    activate(item);
                }
                pressed = null;
                repaint();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                if (focused == null) {
                    focused = selected != null ? selected : first();
                }
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
        addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                var items = items();
                if (items.isEmpty()) {
                    return;
                }
                int index = Math.max(0, items.indexOf(focused != null ? focused : selected));
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_DOWN -> moveFocus(items.get(Math.min(items.size() - 1, index + 1)));
                    case KeyEvent.VK_UP -> moveFocus(items.get(Math.max(0, index - 1)));
                    case KeyEvent.VK_HOME -> moveFocus(items.getFirst());
                    case KeyEvent.VK_END -> moveFocus(items.getLast());
                    case KeyEvent.VK_ENTER, KeyEvent.VK_SPACE -> {
                        if (focused != null) {
                            activate(focused);
                        }
                    }
                    default -> {
                        return;
                    }
                }
                e.consume();
            }
        });
    }

    void add(Item item) {
        rows.add(new Row(item, null));
        revalidate();
        repaint();
    }

    /** Starts a titled group of items. */
    void section(String title) {
        rows.add(new Row(null, title));
        revalidate();
        repaint();
    }

    void select(String id) {
        items().stream().filter(i -> i.id().equals(id) && !i.footer()).findFirst().ifPresent(item -> move(item, false));
    }

    String selectedId() {
        return selected == null ? "" : selected.id();
    }

    void badge(String id, Badge badge) {
        var previous = badges.get(id);
        if (badge == null ? previous != null : !badge.equals(previous)) {
            if (badge == null) {
                badges.remove(id);
            } else {
                badges.put(id, badge);
            }
            repaint();
        }
    }

    void setCompact(boolean value) {
        if (compact != value) {
            compact = value;
            if (selected != null) {
                indicatorY = -1;
                move(selected, false);
            }
            revalidate();
            repaint();
        }
    }

    boolean isCompact() {
        return compact;
    }

    private List<Item> items() {
        var list = new ArrayList<Item>();
        rows.stream().filter(r -> !r.isSection() && !r.item().footer()).forEach(r -> list.add(r.item()));
        rows.stream().filter(r -> !r.isSection() && r.item().footer()).forEach(r -> list.add(r.item()));
        return list;
    }

    private Item first() {
        var items = items();
        return items.isEmpty() ? null : items.getFirst();
    }

    private void moveFocus(Item item) {
        focused = item;
        focusVisible = true;
        repaint();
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
            indicatorHeight = 16;
            repaint();
            return;
        }
        double from = indicatorY;
        animation = Animator.run(280, Animator.DECELERATE, t -> {
            indicatorY = from + (target - from) * t;
            indicatorHeight = 16 + 12 * Math.sin(t * Math.PI);
            repaint();
        }, null);
    }

    private void setHover(Item item) {
        if (item == hover) {
            return;
        }
        hover = item;
        setCursor(item == null ? java.awt.Cursor.getDefaultCursor() : java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        if (hoverAnimation != null) {
            hoverAnimation.cancel();
        }
        var start = new HashMap<>(hoverLevel);
        hoverAnimation = Animator.run(140, Animator.EASE_OUT, t -> {
            for (var row : rows) {
                if (row.isSection()) {
                    continue;
                }
                var it = row.item();
                float from = start.getOrDefault(it, 0f);
                float to = it == hover ? 1f : 0f;
                hoverLevel.put(it, (float) (from + (to - from) * t));
            }
            repaint();
        }, null);
    }

    private Item itemAt(int y) {
        for (var row : rows) {
            if (row.isSection()) {
                continue;
            }
            int top = y(row.item());
            if (y >= top && y < top + ITEM_HEIGHT) {
                return row.item();
            }
        }
        return null;
    }

    private int y(Item target) {
        if (!target.footer()) {
            int y = TOP;
            for (var row : rows) {
                if (row.isSection()) {
                    y += compact ? 12 : SECTION_HEIGHT;
                    continue;
                }
                if (row.item().footer()) {
                    continue;
                }
                if (row.item() == target) {
                    return y;
                }
                y += ITEM_HEIGHT + GAP;
            }
            return y;
        }
        var footers = rows.stream().filter(r -> !r.isSection() && r.item().footer()).map(Row::item).toList();
        int index = footers.indexOf(target);
        return getHeight() - 10 - (footers.size() - index) * (ITEM_HEIGHT + GAP);
    }

    @Override
    public String getToolTipText(MouseEvent event) {
        var item = itemAt(event.getY());
        if (item == null) {
            return null;
        }
        var badge = badges.get(item.id());
        var text = new StringBuilder(item.label());
        if (badge != null && !badge.text().isEmpty()) {
            text.append(" · ").append(badge.text());
        }
        if (!item.hint().isEmpty()) {
            text.append("   ").append(item.hint());
        }
        return compact || !item.hint().isEmpty() || badge != null ? text.toString() : null;
    }

    @Override
    public Point getToolTipLocation(MouseEvent event) {
        var item = itemAt(event.getY());
        return item == null ? null : new Point(getWidth() + 4, y(item) + 6);
    }

    @Override
    public Dimension getPreferredSize() {
        int height = TOP;
        for (var row : rows) {
            height += row.isSection() ? SECTION_HEIGHT : ITEM_HEIGHT + GAP;
        }
        return new Dimension(compact ? COMPACT_WIDTH : WIDTH, height + 20);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            int sectionY = TOP;
            for (var row : rows) {
                if (row.isSection()) {
                    paintSection(g, row.section(), sectionY);
                    sectionY += compact ? 12 : SECTION_HEIGHT;
                } else if (!row.item().footer()) {
                    sectionY += ITEM_HEIGHT + GAP;
                }
            }
            boolean footerSeparator = false;
            for (var row : rows) {
                if (row.isSection()) {
                    continue;
                }
                var item = row.item();
                if (item.footer() && !footerSeparator) {
                    footerSeparator = true;
                    int line = y(item) - 8;
                    g.setColor(Theme.STROKE);
                    g.drawLine(16, line, getWidth() - 16, line);
                }
                paintItem(g, item);
            }
            if (selected != null && indicatorY >= 0) {
                g.setColor(Theme.ACCENT);
                double y = indicatorY + (16 - indicatorHeight) / 2;
                g.fill(new RoundRectangle2D.Double(9, y, 3, indicatorHeight, 3, 3));
            }
        } finally {
            g.dispose();
        }
    }

    private void paintSection(Graphics2D g, String title, int y) {
        if (compact) {
            g.setColor(Theme.STROKE);
            g.drawLine(18, y + 6, getWidth() - 18, y + 6);
            return;
        }
        g.setFont(Theme.CAPTION_STRONG);
        g.setColor(Theme.TEXT_DISABLED);
        var fm = g.getFontMetrics();
        var text = Theme.fit(title.toUpperCase(java.util.Locale.ROOT), fm, getWidth() - 40);
        g.drawString(text, 22, y + SECTION_HEIGHT - 9);
    }

    private void paintItem(Graphics2D g, Item item) {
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
        } else {
            float level = hoverLevel.getOrDefault(item, 0f);
            if (level > 0.01f) {
                g.setColor(Theme.alpha(Theme.SURFACE, Math.round(170 * level)));
                g.fill(shape);
            }
        }
        if (focusVisible && isFocusOwner() && item == focused) {
            g.setColor(Theme.ACCENT);
            g.setStroke(new BasicStroke(1.6f));
            g.draw(new RoundRectangle2D.Float(7, top - 1, getWidth() - 14, ITEM_HEIGHT + 2, 12, 12));
        }
        var color = item == selected ? Theme.TEXT : Theme.TEXT_SECONDARY;
        int iconX = compact ? (getWidth() - 16) / 2 : 24;
        new Glyph(item.glyph(), 16, item == selected ? Theme.ACCENT_TEXT : color)
                .paintIcon(this, g, iconX, top + (ITEM_HEIGHT - 16) / 2);
        var badge = badges.get(item.id());
        if (compact) {
            if (badge != null) {
                g.setColor(badge.color());
                g.fill(new Ellipse2D.Float(iconX + 12, top + 7, 7, 7));
                g.setColor(Theme.SIDEBAR);
                g.setStroke(new BasicStroke(1.5f));
                g.draw(new Ellipse2D.Float(iconX + 12, top + 7, 7, 7));
            }
            return;
        }
        int right = getWidth() - 18;
        if (badge != null) {
            right = paintBadge(g, badge, right, top);
        } else if (!item.hint().isEmpty() && (item == hover || item == focused && focusVisible)) {
            g.setFont(Theme.CAPTION);
            g.setColor(Theme.TEXT_DISABLED);
            var fm = g.getFontMetrics();
            int w = fm.stringWidth(item.hint());
            g.drawString(item.hint(), right - w, top + (ITEM_HEIGHT - fm.getHeight()) / 2 + fm.getAscent());
            right -= w + 8;
        }
        g.setFont(item == selected ? Theme.BODY_STRONG : Theme.BODY);
        g.setColor(color);
        var fm = g.getFontMetrics();
        g.drawString(Theme.fit(item.label(), fm, right - 52), 52, top + (ITEM_HEIGHT - fm.getHeight()) / 2 + fm.getAscent());
    }

    private int paintBadge(Graphics2D g, Badge badge, int right, int top) {
        if (badge.text().isEmpty()) {
            g.setColor(badge.color());
            g.fill(new Ellipse2D.Float(right - 8, top + ITEM_HEIGHT / 2f - 4, 8, 8));
            return right - 16;
        }
        g.setFont(Theme.CAPTION_STRONG);
        var fm = g.getFontMetrics();
        int w = Math.max(20, fm.stringWidth(badge.text()) + 12);
        int h = 18;
        int x = right - w;
        int y = top + (ITEM_HEIGHT - h) / 2;
        g.setColor(Theme.alpha(badge.color(), 34));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, h, h));
        g.setColor(badge.color());
        g.drawString(badge.text(), x + (w - fm.stringWidth(badge.text())) / 2f, y + (h - fm.getHeight()) / 2f + fm.getAscent());
        return x - 8;
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override
                public AccessibleRole getAccessibleRole() {
                    return AccessibleRole.LIST;
                }

                @Override
                public String getAccessibleName() {
                    return selected == null ? "" : selected.label();
                }
            };
        }
        return accessibleContext;
    }
}
