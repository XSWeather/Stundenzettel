package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.SecuritySettings;
import dev.yooproject.security.Turnstile;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * The "I am not a robot" box of the registration form. Clicking it opens the Cloudflare Turnstile check in
 * the browser; when it succeeds the box turns green and holds a one-time pass for the registration.
 */
final class CaptchaBox extends javax.swing.JPanel {

    private static final Logger LOG = Logger.getLogger(CaptchaBox.class.getName());

    private enum State { IDLE, WAITING, PASSED, FAILED }

    private final Supplier<SecuritySettings> rules;
    private final Clock clock;
    private final Runnable onChange;
    private final Timer spinner = new Timer(40, e -> spin());
    private final Timer expiry = new Timer(5000, e -> checkExpiry());
    private State state = State.IDLE;
    private String detail = "";
    private Turnstile.Challenge challenge;
    private Turnstile.Pass pass;
    private int angle;
    private boolean hover;

    CaptchaBox(Supplier<SecuritySettings> rules, Clock clock, Runnable onChange) {
        this.rules = rules;
        this.clock = clock;
        this.onChange = onChange;
        setLayout(null);
        setOpaque(false);
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        getAccessibleContext().setAccessibleName(I18n.t("captcha.label"));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                requestFocusInWindow();
                activate();
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                hover = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover = false;
                repaint();
            }
        });
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_SPACE) {
                    activate();
                    e.consume();
                }
            }
        });
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusGained(java.awt.event.FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                repaint();
            }
        });
    }

    private void spin() {
        angle = (angle + 12) % 360;
        repaint();
    }

    boolean passed() {
        return state == State.PASSED && pass != null && pass.isFresh(Instant.now(clock));
    }

    Turnstile.Pass pass() {
        return passed() ? pass : null;
    }

    /** A pass is single-use; after a failed registration the person has to confirm again. */
    void reset() {
        stop();
        pass = null;
        state = State.IDLE;
        detail = "";
        expiry.stop();
        repaint();
        onChange.run();
    }

    void stop() {
        if (challenge != null) {
            challenge.close();
            challenge = null;
        }
        spinner.stop();
    }

    private void activate() {
        if (state == State.PASSED && passed()) {
            return;
        }
        if (state == State.WAITING && challenge != null) {
            if (!Browser.open(challenge.page())) {
                copyLink();
            }
            return;
        }
        start();
    }

    private void start() {
        stop();
        var settings = rules.get();
        try {
            var texts = new Turnstile.Texts(I18n.language().locale().getLanguage(), I18n.t("captcha.pageTitle"),
                    I18n.t("captcha.pageLead"), I18n.t("captcha.pageOk"), I18n.t("captcha.pageFail"),
                    I18n.t("captcha.pageExpired"));
            challenge = Turnstile.start(settings.captchaSiteKey(), settings.captchaSecret(), "register", texts, clock);
        } catch (IOException | IllegalArgumentException e) {
            LOG.warning(() -> "Turnstile could not start: " + e.getMessage());
            fail(Dialogs.error(e));
            return;
        }
        state = State.WAITING;
        detail = I18n.t("captcha.waiting");
        spinner.start();
        repaint();
        onChange.run();
        var running = challenge;
        running.result().whenComplete((result, error) -> SwingUtilities.invokeLater(() -> {
            if (running != challenge) {
                return;
            }
            spinner.stop();
            challenge = null;
            if (result != null) {
                pass = result;
                state = State.PASSED;
                detail = I18n.t("captcha.passed");
                expiry.restart();
                repaint();
                onChange.run();
                var window = SwingUtilities.getWindowAncestor(this);
                if (window != null) {
                    window.toFront();
                }
            } else if (!(error instanceof CancellationException)) {
                var cause = error instanceof CompletionException c && c.getCause() != null ? c.getCause() : error;
                var codes = cause instanceof Turnstile.VerificationException v && !v.codes().isEmpty()
                        ? " (" + String.join(", ", v.codes()) + ")" : "";
                fail(I18n.t(cause.getMessage()) + codes);
            }
        }));
        if (!Browser.open(running.page())) {
            copyLink();
        }
    }

    private void copyLink() {
        if (challenge == null) {
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(challenge.page().toString()), null);
        detail = I18n.t("captcha.copied");
        repaint();
    }

    private void fail(String message) {
        state = State.FAILED;
        detail = message;
        pass = null;
        spinner.stop();
        repaint();
        onChange.run();
    }

    private void checkExpiry() {
        if (state == State.PASSED && !passed()) {
            expiry.stop();
            state = State.IDLE;
            detail = I18n.t("captcha.expired");
            pass = null;
            repaint();
            onChange.run();
        }
    }

    @Override
    public void removeNotify() {
        stop();
        expiry.stop();
        super.removeNotify();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(330, 62);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Theme.smooth(graphics);
        try {
            int w = getWidth();
            int h = getHeight();
            var frame = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 10, 10);
            g.setColor(state == State.PASSED ? Theme.mix(Theme.SURFACE, Theme.POSITIVE, 0.06) : hover ? Theme.HOVER : Theme.SURFACE_ALT);
            g.fill(frame);
            g.setColor(isFocusOwner() ? Theme.ACCENT : state == State.FAILED ? Theme.NEGATIVE : Theme.STROKE_STRONG);
            g.setStroke(new BasicStroke(isFocusOwner() ? 1.6f : 1f));
            g.draw(frame);

            int box = 24;
            int bx = 16;
            int by = (h - box) / 2;
            switch (state) {
                case WAITING -> {
                    g.setColor(Theme.ACCENT);
                    g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Arc2D.Float(bx + 1, by + 1, box - 2, box - 2, -angle, 270, Arc2D.OPEN));
                }
                case PASSED -> {
                    g.setColor(Theme.POSITIVE);
                    g.fill(new RoundRectangle2D.Float(bx, by, box, box, 6, 6));
                    g.setColor(Theme.SURFACE);
                    g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    var check = new Path2D.Float();
                    check.moveTo(bx + 6, by + 12.5f);
                    check.lineTo(bx + 10.5f, by + 17);
                    check.lineTo(bx + 18.5f, by + 8);
                    g.draw(check);
                }
                default -> {
                    g.setColor(Theme.SURFACE);
                    g.fill(new RoundRectangle2D.Float(bx, by, box, box, 6, 6));
                    g.setColor(state == State.FAILED ? Theme.NEGATIVE : Theme.STROKE_STRONG);
                    g.setStroke(new BasicStroke(1.6f));
                    g.draw(new RoundRectangle2D.Float(bx, by, box, box, 6, 6));
                }
            }

            g.setFont(Theme.BODY_STRONG);
            g.setColor(Theme.TEXT);
            var fm = g.getFontMetrics();
            int textX = bx + box + 14;
            int brandWidth = 86;
            var title = state == State.PASSED ? I18n.t("captcha.done") : I18n.t("captcha.label");
            boolean twoLines = !detail.isEmpty();
            int baseline = twoLines ? h / 2 - 2 : (h - fm.getHeight()) / 2 + fm.getAscent();
            g.drawString(Theme.fit(title, fm, w - textX - brandWidth), textX, baseline);
            if (twoLines) {
                g.setFont(Theme.CAPTION);
                g.setColor(state == State.FAILED ? Theme.NEGATIVE : state == State.PASSED ? Theme.POSITIVE : Theme.TEXT_SECONDARY);
                var cm = g.getFontMetrics();
                g.drawString(Theme.fit(detail, cm, w - textX - brandWidth), textX, baseline + cm.getHeight() + 1);
            }

            g.setFont(Theme.CAPTION_STRONG);
            g.setColor(new java.awt.Color(0xF38020));
            var bm = g.getFontMetrics();
            var cloud = "Cloudflare";
            g.drawString(cloud, w - 14 - bm.stringWidth(cloud), h / 2 - 1);
            g.setFont(Theme.CAPTION);
            g.setColor(Theme.TEXT_SECONDARY);
            var sm = g.getFontMetrics();
            var turnstile = "Turnstile";
            g.drawString(turnstile, w - 14 - sm.stringWidth(turnstile), h / 2 + sm.getHeight());
        } finally {
            g.dispose();
        }
    }
}
