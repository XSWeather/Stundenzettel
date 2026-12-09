package dev.yooproject.ui;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.RoundRectangle2D;

final class FluentButton extends JButton {

    enum Kind { PRIMARY, STANDARD, SUBTLE, DANGER }

    private static final float ARC = 9f;
    private static final BasicStroke FOCUS_RING = new BasicStroke(1.5f);

    private final Kind kind;
    private final AnimatedColor fill;

    FluentButton(String text, Kind kind) {
        this(text, null, kind);
    }

    FluentButton(String text, Icon icon, Kind kind) {
        super(text, icon);
        this.kind = kind;
        this.fill = new AnimatedColor(this, base(), 140);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setRolloverEnabled(true);
        setIconTextGap(8);
        setFont(kind == Kind.PRIMARY || kind == Kind.DANGER ? Theme.BODY_STRONG : Theme.BODY);
        setForeground(kind == Kind.PRIMARY || kind == Kind.DANGER ? Color.WHITE : Theme.TEXT);
        setBorder(new EmptyBorder(8, 16, 8, 16));
        getModel().addChangeListener(e -> fill.to(target()));
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
    }

    static FluentButton icon(Icon icon, String tooltip) {
        var button = new FluentButton(null, icon, Kind.SUBTLE);
        button.setToolTipText(tooltip);
        button.getAccessibleContext().setAccessibleName(tooltip);
        button.setBorder(new EmptyBorder(8, 8, 8, 8));
        return button;
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (fill != null) {
            fill.snap(target());
        }
    }

    private Color base() {
        return switch (kind) {
            case PRIMARY -> Theme.ACCENT;
            case DANGER -> Theme.NEGATIVE;
            case STANDARD -> Theme.SURFACE;
            case SUBTLE -> Theme.alpha(Theme.HOVER, 0);
        };
    }

    private Color target() {
        var model = getModel();
        if (!isEnabled()) {
            return switch (kind) {
                case PRIMARY -> Theme.ACCENT_DISABLED;
                case DANGER -> Theme.mix(Theme.NEGATIVE, Color.WHITE, 0.55);
                case STANDARD -> Theme.SURFACE_ALT;
                case SUBTLE -> Theme.alpha(Theme.HOVER, 0);
            };
        }
        boolean pressed = model.isPressed() && model.isArmed();
        boolean hover = model.isRollover();
        return switch (kind) {
            case PRIMARY -> pressed ? Theme.ACCENT_PRESSED : hover ? Theme.ACCENT_HOVER : Theme.ACCENT;
            case DANGER -> pressed ? Theme.mix(Theme.NEGATIVE, Color.BLACK, 0.2) : hover
                    ? Theme.mix(Theme.NEGATIVE, Color.BLACK, 0.1) : Theme.NEGATIVE;
            case STANDARD -> pressed ? Theme.PRESSED : hover ? Theme.HOVER : Theme.SURFACE;
            case SUBTLE -> pressed ? Theme.PRESSED : hover ? Theme.HOVER : Theme.alpha(Theme.HOVER, 0);
        };
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            var shape = new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, getHeight() - 1f, ARC, ARC);
            g.setColor(fill.get());
            g.fill(shape);
            if (kind == Kind.STANDARD) {
                g.setColor(isEnabled() ? Theme.STROKE_STRONG : Theme.STROKE);
                g.draw(shape);
            }
            if (isFocusOwner()) {
                g.setColor(kind == Kind.PRIMARY || kind == Kind.DANGER ? Theme.TEXT : Theme.ACCENT);
                g.setStroke(FOCUS_RING);
                g.draw(new RoundRectangle2D.Float(1f, 1f, getWidth() - 2f, getHeight() - 2f, ARC, ARC));
            }
        } finally {
            g.dispose();
        }
        super.paintComponent(graphics);
    }
}
