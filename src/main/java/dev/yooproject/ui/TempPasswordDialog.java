package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.User;

import javax.swing.Box;
import javax.swing.JLabel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;

final class TempPasswordDialog extends FluentDialog {

    TempPasswordDialog(Component parent, User user, String password) {
        super(parent, I18n.t("team.tempTitle"));
        var text = new JLabel("<html><div style='width:360px'>" + dev.yooproject.model.Text.html(I18n.t("team.tempText", user.displayName())) + "</div></html>");
        text.setForeground(Theme.TEXT_SECONDARY);
        var field = new JTextField(password);
        field.setEditable(false);
        field.setFont(Theme.VALUE);
        var copy = new FluentButton(I18n.t("common.copy"), FluentButton.Kind.STANDARD);
        copy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(password), null));
        var line = Theme.panel(new BorderLayout(8, 0));
        line.add(field, BorderLayout.CENTER);
        line.add(copy, BorderLayout.EAST);

        var body = Theme.panel(new BorderLayout(0, 14));
        body.add(text, BorderLayout.NORTH);
        body.add(line, BorderLayout.CENTER);

        var close = new FluentButton(I18n.t("common.done"), FluentButton.Kind.PRIMARY);
        close.addActionListener(e -> dispose());
        var buttons = Theme.panel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        buttons.add(close);
        buttons.add(Box.createHorizontalStrut(0));
        getRootPane().setDefaultButton(close);
        layout(body, buttons);
    }
}
