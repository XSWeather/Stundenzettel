package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;

import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;

final class Dialogs {

    enum Tone { INFO, SUCCESS, WARNING, ERROR }

    private Dialogs() {
    }

    static void message(Component parent, Tone tone, String title, String text) {
        new MessageDialog(parent, tone, title, text, null, I18n.t("common.ok"), false).showDialog();
    }

    static boolean confirm(Component parent, String title, String text, String confirmLabel, boolean danger) {
        var dialog = new MessageDialog(parent, danger ? Tone.WARNING : Tone.INFO, title, text, confirmLabel,
                I18n.t("common.cancel"), danger);
        dialog.showDialog();
        return dialog.confirmed;
    }

    static int choose(Component parent, Tone tone, String title, String text, String... options) {
        var dialog = new MessageDialog(parent, tone, title, text, options);
        dialog.showDialog();
        return dialog.choice;
    }

    static String error(Throwable error) {
        var message = error.getMessage();
        if (message == null || message.isBlank()) {
            return error.getClass().getSimpleName();
        }
        var translated = I18n.t(message);
        return translated.equals(message) || !message.matches("[a-z]+(\\.[A-Za-z]+)+") ? message : translated;
    }

    static Color toneColor(Tone tone) {
        return switch (tone) {
            case INFO -> Theme.ACCENT;
            case SUCCESS -> Theme.POSITIVE;
            case WARNING -> Theme.WARNING;
            case ERROR -> Theme.NEGATIVE;
        };
    }

    static Glyph.Kind toneGlyph(Tone tone) {
        return switch (tone) {
            case INFO -> Glyph.Kind.INFO;
            case SUCCESS -> Glyph.Kind.CHECK;
            case WARNING -> Glyph.Kind.WARNING;
            case ERROR -> Glyph.Kind.ERROR;
        };
    }

    private static final class MessageDialog extends FluentDialog {
        private boolean confirmed;
        private int choice = -1;

        MessageDialog(Component parent, Tone tone, String title, String text, String[] options) {
            super(parent, title);
            var buttons = Theme.panel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
            for (int i = 0; i < options.length; i++) {
                int index = i;
                var button = new FluentButton(options[i], i == 0 ? FluentButton.Kind.PRIMARY : FluentButton.Kind.STANDARD);
                button.addActionListener(e -> {
                    choice = index;
                    dispose();
                });
                if (i > 0) {
                    buttons.add(Box.createHorizontalStrut(8));
                }
                buttons.add(button);
                if (i == 0) {
                    getRootPane().setDefaultButton(button);
                }
            }
            layout(body(tone, text), buttons);
        }

        MessageDialog(Component parent, Tone tone, String title, String text, String confirmLabel, String closeLabel,
                      boolean danger) {
            super(parent, title);
            var buttons = Theme.panel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
            if (confirmLabel != null) {
                var confirm = new FluentButton(confirmLabel, danger ? FluentButton.Kind.DANGER : FluentButton.Kind.PRIMARY);
                confirm.addActionListener(e -> {
                    confirmed = true;
                    dispose();
                });
                buttons.add(confirm);
                buttons.add(Box.createHorizontalStrut(8));
                getRootPane().setDefaultButton(confirm);
            }
            var close = new FluentButton(closeLabel, confirmLabel == null ? FluentButton.Kind.PRIMARY : FluentButton.Kind.STANDARD);
            close.addActionListener(e -> dispose());
            buttons.add(close);
            if (confirmLabel == null) {
                getRootPane().setDefaultButton(close);
            }
            layout(body(tone, text), buttons);
        }

        private static JComponent body(Tone tone, String text) {
            var body = Theme.panel(new BorderLayout(14, 0));
            var icon = new JLabel(new Glyph(toneGlyph(tone), 22, toneColor(tone)));
            icon.setVerticalAlignment(JLabel.TOP);
            body.add(icon, BorderLayout.WEST);
            var area = new JTextArea(text);
            area.setEditable(false);
            area.setFocusable(false);
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            area.setOpaque(false);
            area.setBorder(null);
            area.setFont(Theme.BODY);
            area.setForeground(Theme.TEXT);
            area.setSize(new Dimension(380, Short.MAX_VALUE));
            area.setPreferredSize(new Dimension(380, area.getPreferredSize().height));
            body.add(area, BorderLayout.CENTER);
            return body;
        }
    }
}
