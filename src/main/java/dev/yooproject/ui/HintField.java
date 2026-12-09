package dev.yooproject.ui;

import javax.swing.JTextField;
import java.awt.Graphics;

class HintField extends JTextField {

    private final String hint;

    HintField(String hint, int columns) {
        super(columns);
        this.hint = hint;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (!getText().isEmpty() || isFocusOwner()) {
            return;
        }
        var g = Theme.smooth(graphics);
        try {
            var insets = getInsets();
            g.setFont(getFont());
            g.setColor(Theme.TEXT_DISABLED);
            var fm = g.getFontMetrics();
            g.drawString(Theme.fit(hint, fm, getWidth() - insets.left - insets.right), insets.left,
                    (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
        } finally {
            g.dispose();
        }
    }
}
