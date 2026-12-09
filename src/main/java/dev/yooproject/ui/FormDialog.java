package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;

import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.Optional;

abstract class FormDialog<T> extends FluentDialog {

    private final FluentButton confirm;
    private final JLabel message = new JLabel(" ");
    private T result;

    FormDialog(Component parent, String title, String confirmText) {
        super(parent, title);
        this.confirm = new FluentButton(confirmText, FluentButton.Kind.PRIMARY);
    }

    protected abstract T collect();

    protected String describe(T value) {
        return " ";
    }

    protected void validate(T value) {
    }

    protected final void build(JComponent form) {
        var cancel = new FluentButton(I18n.t("common.cancel"), FluentButton.Kind.STANDARD);
        confirm.addActionListener(e -> accept());
        cancel.addActionListener(e -> dispose());
        message.setFont(Theme.CAPTION);

        var body = Theme.panel(new BorderLayout(0, 12));
        body.add(form, BorderLayout.CENTER);
        body.add(message, BorderLayout.SOUTH);

        var buttons = Theme.panel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        buttons.add(confirm);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(cancel);
        getRootPane().setDefaultButton(confirm);
        revalidateInput();
        layout(body, buttons);
    }

    protected final void revalidateInput() {
        try {
            var value = collect();
            confirm.setEnabled(true);
            try {
                validate(value);
                message.setForeground(Theme.TEXT_SECONDARY);
                message.setText(describe(value));
            } catch (RuntimeException e) {
                message.setForeground(Theme.NEGATIVE);
                message.setText(Dialogs.error(e));
            }
        } catch (IllegalArgumentException e) {
            confirm.setEnabled(false);
            message.setForeground(Theme.NEGATIVE);
            message.setText(Dialogs.error(e));
        }
    }

    final Optional<T> open() {
        showDialog();
        return Optional.ofNullable(result);
    }

    private void accept() {
        try {
            var value = collect();
            validate(value);
            result = value;
            dispose();
        } catch (IllegalArgumentException e) {
            revalidateInput();
            Dialogs.message(getRootPane(), Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
        } catch (IllegalStateException e) {
            Dialogs.message(getRootPane(), Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
        }
    }
}
