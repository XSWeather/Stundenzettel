package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.security.DeviceInfo;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.service.AuthException;
import dev.yooproject.service.TimeClock;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.awt.geom.RoundRectangle2D;
import java.util.concurrent.ExecutionException;

/**
 * Locked window: the time sheet is hidden, the clock keeps running, and the password of the signed-in person
 * unlocks it again. Failed attempts count towards the normal lock-out and appear in the sign-in history.
 */
final class LockScreen extends JPanel {

    private final Session session;
    private final Runnable onUnlock;
    private final Runnable onLogout;
    private final PasswordInput password = new PasswordInput();
    private final JLabel error = new JLabel(" ");
    private final JLabel caps = new JLabel(" ");
    private final JLabel clockLine = new JLabel(" ");
    private final FluentButton unlock = new FluentButton(I18n.t("lock.unlock"), FluentButton.Kind.PRIMARY);
    private final ProgressRing ring = new ProgressRing(18);
    private final Timer ticker = new Timer(1000, e -> tick());
    private long lockedSeconds;

    LockScreen(Session session, Runnable onUnlock, Runnable onLogout) {
        super(new GridBagLayout());
        this.session = session;
        this.onUnlock = onUnlock;
        this.onLogout = onLogout;
        setBackground(Theme.BACKGROUND);
        var user = session.user();

        var avatar = new JLabel(Avatar.of(user.initials(), user.id(), 72));
        avatar.setHorizontalAlignment(JLabel.LEADING);
        var name = new JLabel(user.displayName());
        name.setFont(Theme.TITLE);
        var email = new JLabel(user.email());
        email.setFont(Theme.BODY);
        email.setForeground(Theme.TEXT_SECONDARY);
        var lockedLabel = new JLabel(I18n.t("lock.title"), new Glyph(Glyph.Kind.LOCK, 14, Theme.TEXT_SECONDARY), JLabel.LEADING);
        lockedLabel.setFont(Theme.CAPTION_STRONG);
        lockedLabel.setForeground(Theme.TEXT_SECONDARY);
        lockedLabel.setIconTextGap(6);
        clockLine.setFont(Theme.BODY);
        error.setFont(Theme.CAPTION);
        error.setForeground(Theme.NEGATIVE);
        caps.setFont(Theme.CAPTION);
        caps.setForeground(Theme.WARNING);
        ring.setColor(Theme.ACCENT);
        password.field().getAccessibleContext().setAccessibleName(I18n.t("auth.password"));
        password.field().addActionListener(e -> submit());
        CapsLock.watch(password.field(), caps);
        unlock.addActionListener(e -> submit());
        var other = new FluentButton(I18n.t("lock.signOut"), FluentButton.Kind.SUBTLE);
        other.setForeground(Theme.ACCENT_TEXT);
        other.addActionListener(e -> onLogout.run());

        var buttons = Theme.panel(new BorderLayout());
        var left = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        left.add(unlock);
        left.add(Box.createHorizontalStrut(12));
        left.add(ring);
        buttons.add(left, BorderLayout.WEST);
        buttons.add(other, BorderLayout.EAST);

        var card = new JPanel() {
            @Override
            protected void paintComponent(Graphics graphics) {
                var g = Theme.smooth(graphics);
                try {
                    g.setColor(Theme.SURFACE);
                    g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1f, getHeight() - 1f, 18, 18));
                    g.setColor(Theme.STROKE);
                    g.draw(new RoundRectangle2D.Float(0, 0, getWidth() - 1f, getHeight() - 1f, 18, 18));
                } finally {
                    g.dispose();
                }
            }
        };
        card.setOpaque(false);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(javax.swing.BorderFactory.createEmptyBorder(32, 36, 28, 36));
        for (Component c : new Component[]{avatar, Box.createVerticalStrut(14), name, Box.createVerticalStrut(2), email,
                Box.createVerticalStrut(12), lockedLabel, Box.createVerticalStrut(4), clockLine, Box.createVerticalStrut(18),
                password, Box.createVerticalStrut(4), caps, error, Box.createVerticalStrut(14), buttons}) {
            if (c instanceof javax.swing.JComponent j) {
                j.setAlignmentX(LEFT_ALIGNMENT);
                if (!(c instanceof Box.Filler)) {
                    j.setMaximumSize(new Dimension(Integer.MAX_VALUE, j.getPreferredSize().height));
                }
            }
            card.add(c);
        }
        card.setPreferredSize(new Dimension(420, card.getPreferredSize().height));
        add(card);
        tick();
    }

    void start() {
        ticker.start();
        SwingUtilities.invokeLater(password.field()::requestFocusInWindow);
    }

    void stop() {
        ticker.stop();
        password.clear();
    }

    private void tick() {
        var clock = session.clock();
        clockLine.setText(switch (clock.status()) {
            case RUNNING -> I18n.t("lock.running", Durations.clock(clock.runningNet()));
            case PAUSED -> I18n.t("lock.paused", Durations.clock(clock.runningNet()));
            case OFF -> I18n.t("lock.off", Durations.format(clock.netToday()));
        });
        clockLine.setForeground(clock.status() == TimeClock.Status.RUNNING ? Theme.POSITIVE : Theme.TEXT_SECONDARY);
        if (lockedSeconds > 0) {
            lockedSeconds--;
            if (lockedSeconds == 0) {
                error.setText(" ");
                unlock.setEnabled(true);
            } else {
                error.setText(I18n.t("auth.lockedCountdown", Durations.clock(java.time.Duration.ofSeconds(lockedSeconds))));
            }
        }
    }

    private void submit() {
        if (lockedSeconds > 0 || !unlock.isEnabled()) {
            return;
        }
        var secret = password.password();
        if (secret.length == 0) {
            error.setText(I18n.t("lock.enterPassword"));
            return;
        }
        var context = session.context();
        var email = session.user().email();
        boolean lookup = context.org().security().publicIpLookup();
        unlock.setEnabled(false);
        ring.spin(true);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                try {
                    context.auth().login(email, secret);
                    return null;
                } catch (AuthException e) {
                    context.sessions().failed(email, e, DeviceInfo.detect(lookup));
                    throw e;
                } finally {
                    PasswordHasher.wipe(secret);
                }
            }

            @Override
            protected void done() {
                ring.spin(false);
                password.clear();
                try {
                    get();
                    error.setText(" ");
                    unlock.setEnabled(true);
                    onUnlock.run();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    unlock.setEnabled(true);
                    if (e.getCause() instanceof AuthException auth && auth.getMessage().equals("error.login.locked")) {
                        lockedSeconds = ((Number) auth.arguments()[0]).longValue();
                        unlock.setEnabled(false);
                        error.setText(I18n.t("auth.lockedCountdown", Durations.clock(java.time.Duration.ofSeconds(lockedSeconds))));
                    } else if (e.getCause() instanceof AuthException auth) {
                        error.setText(I18n.t(auth.getMessage().equals("error.login.inactive") ? "error.login.inactive"
                                : "lock.wrongPassword"));
                    } else {
                        error.setText(Dialogs.error(e.getCause()));
                    }
                    password.field().requestFocusInWindow();
                }
            }
        }.execute();
    }
}
