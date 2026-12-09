package dev.yooproject.ui;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JSpinner;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicSpinnerUI;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.geom.RoundRectangle2D;

public final class FluentSpinnerUI extends BasicSpinnerUI {

    public static ComponentUI createUI(JComponent c) {
        return new FluentSpinnerUI();
    }

    @Override
    protected void installDefaults() {
        super.installDefaults();
        spinner.setOpaque(false);
    }

    @Override
    protected Component createNextButton() {
        var button = button(Chevron.Direction.UP);
        installNextButtonListeners(button);
        return button;
    }

    @Override
    protected Component createPreviousButton() {
        var button = button(Chevron.Direction.DOWN);
        installPreviousButtonListeners(button);
        return button;
    }

    @Override
    protected JComponent createEditor() {
        var editor = super.createEditor();
        if (editor instanceof JSpinner.DefaultEditor d) {
            d.setOpaque(false);
            var field = d.getTextField();
            field.setBorder(new EmptyBorder(5, 8, 5, 2));
            field.setOpaque(false);
            field.setBackground(Theme.SURFACE);
        }
        return editor;
    }

    @Override
    protected void replaceEditor(JComponent oldEditor, JComponent newEditor) {
        super.replaceEditor(oldEditor, newEditor);
        if (newEditor instanceof JSpinner.DefaultEditor d) {
            d.setOpaque(false);
            d.getTextField().setBorder(new EmptyBorder(5, 8, 5, 2));
            d.getTextField().setOpaque(false);
        }
    }

    @Override
    public void paint(Graphics graphics, JComponent c) {
        var g = Theme.smooth(graphics);
        try {
            g.setColor(c.isEnabled() ? Theme.SURFACE : Theme.SURFACE_ALT);
            g.fill(new RoundRectangle2D.Float(1, 1, c.getWidth() - 2f, c.getHeight() - 2f, 8, 8));
        } finally {
            g.dispose();
        }
        super.paint(graphics, c);
    }

    private static JButton button(Chevron.Direction direction) {
        var button = new JButton(new Chevron(direction, 10));
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusable(false);
        button.setOpaque(false);
        button.setBorder(new EmptyBorder(0, 4, 0, 6));
        button.setPreferredSize(new Dimension(22, 12));
        return button;
    }
}
