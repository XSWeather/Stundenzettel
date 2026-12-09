package dev.yooproject.ui;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.geom.RoundRectangle2D;

public final class FluentComboBoxUI extends BasicComboBoxUI {

    public static ComponentUI createUI(JComponent c) {
        return new FluentComboBoxUI();
    }

    @Override
    protected void installDefaults() {
        super.installDefaults();
        comboBox.setOpaque(false);
        padding = new Insets(4, 8, 4, 4);
        comboBox.setMaximumRowCount(12);
    }

    @Override
    protected javax.swing.ComboBoxEditor createEditor() {
        var editor = super.createEditor();
        if (editor.getEditorComponent() instanceof javax.swing.JTextField field) {
            field.setBorder(new EmptyBorder(5, 9, 5, 4));
            field.setOpaque(false);
        }
        return editor;
    }

    @Override
    protected JButton createArrowButton() {
        var button = new JButton(new Chevron(Chevron.Direction.DOWN));
        button.setBorder(new EmptyBorder(0, 6, 0, 10));
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusable(false);
        button.setOpaque(false);
        return button;
    }

    @Override
    public void paint(Graphics graphics, JComponent c) {
        var g = Theme.smooth(graphics);
        try {
            g.setColor(comboBox.isEnabled() ? Theme.SURFACE : Theme.SURFACE_ALT);
            g.fill(new RoundRectangle2D.Float(1, 1, c.getWidth() - 2f, c.getHeight() - 2f, 8, 8));
        } finally {
            g.dispose();
        }
        super.paint(graphics, c);
    }

    @Override
    public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
    }

    @Override
    public void paintCurrentValue(Graphics g, Rectangle bounds, boolean hasFocus) {
        ListCellRenderer<Object> renderer = comboBox.getRenderer();
        var c = renderer.getListCellRendererComponent(listBox, comboBox.getSelectedItem(), -1, false, false);
        c.setFont(comboBox.getFont());
        c.setForeground(comboBox.isEnabled() ? Theme.TEXT : Theme.TEXT_DISABLED);
        c.setBackground(Theme.SURFACE);
        if (c instanceof JComponent j) {
            j.setOpaque(false);
        }
        currentValuePane.paintComponent(g, c, comboBox, bounds.x, bounds.y, bounds.width, bounds.height, false);
    }

    @Override
    protected ComboPopup createPopup() {
        var popup = new BasicComboPopup(comboBox) {
            @Override
            protected void configurePopup() {
                super.configurePopup();
                setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(Theme.STROKE_STRONG), new EmptyBorder(4, 4, 4, 4)));
                setBackground(Theme.SURFACE);
            }

            @Override
            protected void configureList() {
                super.configureList();
                list.setFixedCellHeight(30);
                list.setBackground(Theme.SURFACE);
            }
        };
        popup.getAccessibleContext();
        return popup;
    }

    @Override
    protected ListCellRenderer<Object> createRenderer() {
        return new Renderer();
    }

    @Override
    public Dimension getMinimumSize(JComponent c) {
        var size = super.getMinimumSize(c);
        return new Dimension(size.width, Math.max(size.height, 32));
    }

    private static final class Renderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
            super.getListCellRendererComponent(list, value, index, selected, false);
            setBorder(new EmptyBorder(4, 8, 4, 8));
            setBackground(selected ? Theme.ACCENT_SOFT : Theme.SURFACE);
            setForeground(Theme.TEXT);
            if (value instanceof Enum<?> e && !(value instanceof dev.yooproject.i18n.Language)
                    && !(value instanceof dev.yooproject.model.FederalState)) {
                setText(dev.yooproject.i18n.I18n.label(e));
            }
            return this;
        }
    }
}
