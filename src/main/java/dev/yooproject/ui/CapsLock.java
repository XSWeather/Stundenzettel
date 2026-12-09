package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;

import javax.swing.JComponent;
import javax.swing.JLabel;
import java.awt.Toolkit;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

/** Shows "Caps Lock is on" next to a password field while it has the focus. */
final class CapsLock {

    private CapsLock() {
    }

    static void watch(JComponent field, JLabel hint) {
        Runnable update = () -> hint.setText(field.isFocusOwner() && isOn() ? I18n.t("auth.capsLock") : " ");
        field.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_CAPS_LOCK) {
                    // The state flips after this event; read it once the key is processed.
                    javax.swing.SwingUtilities.invokeLater(update);
                } else {
                    update.run();
                }
            }

            @Override
            public void keyReleased(KeyEvent e) {
                update.run();
            }
        });
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                update.run();
            }

            @Override
            public void focusLost(FocusEvent e) {
                hint.setText(" ");
            }
        });
    }

    static boolean isOn() {
        try {
            return Toolkit.getDefaultToolkit().getLockingKeyState(KeyEvent.VK_CAPS_LOCK);
        } catch (UnsupportedOperationException | IllegalArgumentException e) {
            return false;
        }
    }
}
