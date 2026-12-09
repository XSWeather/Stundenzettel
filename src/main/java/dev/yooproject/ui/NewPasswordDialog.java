package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Text;
import dev.yooproject.model.User;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.security.PasswordPolicy;

import javax.swing.JLabel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Component;
import java.util.Arrays;

/** First sign-in with a one-time password: the person chooses their own password before continuing. */
final class NewPasswordDialog extends FormDialog<char[]> {

    private final PasswordInput password = new PasswordInput();
    private final PasswordInput repeat = new PasswordInput();
    private final StrengthBar strength = new StrengthBar();

    NewPasswordDialog(Component parent, User user) {
        super(parent, I18n.t("forced.title"), I18n.t("forced.save"));
        var lead = new JLabel("<html><div style='width:340px'>" + Text.html(I18n.t("forced.text", user.displayName()))
                + "</div></html>");
        lead.setForeground(Theme.TEXT_SECONDARY);
        DocumentListener listener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                update();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                update();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                update();
            }
        };
        password.field().getDocument().addDocumentListener(listener);
        repeat.field().getDocument().addDocumentListener(listener);
        build(new Form()
                .full(lead)
                .row(I18n.t("settings.newPassword"), password)
                .row("", strength)
                .row(I18n.t("auth.repeat"), repeat));
    }

    private void update() {
        var value = password.password();
        strength.setScore(PasswordPolicy.strength(value));
        PasswordHasher.wipe(value);
        revalidateInput();
    }

    @Override
    protected char[] collect() {
        var first = password.password();
        var second = repeat.password();
        try {
            var violation = PasswordPolicy.violation(first);
            if (violation != null) {
                PasswordHasher.wipe(first);
                throw new IllegalArgumentException(I18n.t(violation, PasswordPolicy.MIN_LENGTH));
            }
            if (!Arrays.equals(first, second)) {
                PasswordHasher.wipe(first);
                throw new IllegalArgumentException("error.password.mismatch");
            }
            return first;
        } finally {
            PasswordHasher.wipe(second);
        }
    }
}
