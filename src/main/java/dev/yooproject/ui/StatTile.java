package dev.yooproject.ui;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.border.EmptyBorder;
import java.awt.Color;

final class StatTile extends Card {

    private final JLabel value = new JLabel("–");
    private final JLabel hint = new JLabel(" ");

    StatTile(String caption) {
        super(null);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(new EmptyBorder(12, 16, 12, 16));

        var title = new JLabel(caption);
        title.setFont(Theme.CAPTION);
        title.setForeground(Theme.TEXT_SECONDARY);
        value.setFont(Theme.VALUE);
        value.setForeground(Theme.TEXT);
        hint.setFont(Theme.CAPTION);
        hint.setForeground(Theme.TEXT_SECONDARY);

        add(title);
        add(Box.createVerticalStrut(3));
        add(value);
        add(Box.createVerticalStrut(1));
        add(hint);
    }

    void show(String text, Color color, String detail) {
        value.setText(text);
        value.setForeground(color);
        hint.setText(detail == null || detail.isEmpty() ? " " : detail);
    }
}
