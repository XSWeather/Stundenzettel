package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;

import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Graphics;
import java.awt.geom.RoundRectangle2D;

final class PasswordInput extends JPanel {

    private final JPasswordField field = new JPasswordField(20);
    private final char echo = field.getEchoChar();
    private boolean visible;

    PasswordInput() {
        super(new BorderLayout());
        setOpaque(false);
        setBorder(new FieldBorder());
        field.setBorder(new EmptyBorder(7, 10, 7, 4));
        field.setOpaque(false);
        var toggle = FluentButton.icon(new Glyph(Glyph.Kind.EYE, 15, Theme.TEXT_SECONDARY), I18n.t("auth.showPassword"));
        toggle.setFocusable(false);
        toggle.setBorder(new EmptyBorder(4, 8, 4, 8));
        toggle.addActionListener(e -> {
            visible = !visible;
            field.setEchoChar(visible ? (char) 0 : echo);
            toggle.setIcon(new Glyph(visible ? Glyph.Kind.EYE_OFF : Glyph.Kind.EYE, 15, Theme.TEXT_SECONDARY));
            field.requestFocusInWindow();
        });
        add(field, BorderLayout.CENTER);
        add(toggle, BorderLayout.EAST);
    }

    JPasswordField field() {
        return field;
    }

    char[] password() {
        return field.getPassword();
    }

    void clear() {
        field.setText("");
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            g.setColor(Theme.SURFACE);
            g.fill(new RoundRectangle2D.Float(1, 1, getWidth() - 2f, getHeight() - 2f, 8, 8));
        } finally {
            g.dispose();
        }
    }
}
