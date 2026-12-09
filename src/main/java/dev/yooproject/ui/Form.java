package dev.yooproject.ui;

import javax.swing.Box;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

final class Form extends JPanel {

    private int row;

    Form() {
        super(new GridBagLayout());
        setOpaque(false);
    }

    Form row(String label, Component... parts) {
        var caption = new JLabel(label);
        caption.setForeground(Theme.TEXT_SECONDARY);

        var c = new GridBagConstraints();
        c.gridy = row++;
        c.gridx = 0;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(6, 0, 6, 18);
        add(caption, c);

        c.gridx = 1;
        c.weightx = 1;
        c.insets = new Insets(6, 0, 6, 0);
        if (parts.length == 1) {
            c.fill = GridBagConstraints.HORIZONTAL;
            add(parts[0], c);
            return this;
        }
        var line = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                line.add(Box.createHorizontalStrut(8));
            }
            line.add(parts[i]);
        }
        add(line, c);
        return this;
    }

    Form section(String title) {
        var label = new JLabel(title);
        label.setFont(Theme.BODY_STRONG);
        label.setForeground(Theme.TEXT);
        var c = new GridBagConstraints();
        c.gridy = row++;
        c.gridx = 0;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(row == 1 ? 0 : 16, 0, 4, 0);
        add(label, c);
        return this;
    }

    Form note(String text) {
        var label = new JLabel("<html><div style='width:360px'>" + text + "</div></html>");
        label.setFont(Theme.CAPTION);
        label.setForeground(Theme.TEXT_SECONDARY);
        var c = new GridBagConstraints();
        c.gridy = row++;
        c.gridx = 0;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(0, 0, 6, 0);
        add(label, c);
        return this;
    }

    Form full(Component component) {
        var c = new GridBagConstraints();
        c.gridy = row++;
        c.gridx = 0;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(6, 0, 6, 0);
        add(component, c);
        return this;
    }

    Form fill() {
        var c = new GridBagConstraints();
        c.gridy = row++;
        c.weighty = 1;
        add(Box.createVerticalGlue(), c);
        return this;
    }
}
