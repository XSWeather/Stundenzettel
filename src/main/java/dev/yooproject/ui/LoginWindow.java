package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.i18n.Language;
import dev.yooproject.model.SessionRecord;
import dev.yooproject.model.Text;
import dev.yooproject.model.User;
import dev.yooproject.security.DeviceInfo;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.security.PasswordPolicy;
import dev.yooproject.service.AuthException;

import javax.swing.Box;
import javax.swing.JCheckBox;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class LoginWindow extends JFrame {

    private final AppContext context;
    private final Consumer<User> onAuthenticated;
    private final Runnable onLanguageChanged;
    private final PageHost host = new PageHost();
    private final Card card = new Card(new BorderLayout());
    private final LoginForm login;
    private final JPanel register;
    private final RestorePanel restore = new RestorePanel();
    private Animator.Animation shake;

    LoginWindow(AppContext context, Consumer<User> onAuthenticated, Runnable onLanguageChanged, Runnable onExit) {
        super(I18n.t("app.name"));
        this.context = context;
        this.onAuthenticated = onAuthenticated;
        this.onLanguageChanged = onLanguageChanged;
        this.login = new LoginForm();
        this.register = selfRegistrationAllowed() ? new RegisterForm() : new RegistrationClosed();

        setIconImages(Theme.appIcons());
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onExit.run();
            }
        });
        setGlassPane(new Scrim());

        var root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.add(brand(), BorderLayout.WEST);
        root.add(formArea(), BorderLayout.CENTER);
        setContentPane(root);
        setMinimumSize(new Dimension(920, 700));
        setSize(1040, 740);
        setLocationRelativeTo(null);
        host.show(context.auth().hasUsers() ? login : register, 0);
    }

    private boolean selfRegistrationAllowed() {
        return !context.auth().hasUsers() || context.org().security().selfRegistration();
    }

    /** Shows the "restoring your session" state while a remembered sign-in is checked. */
    void showRestoring(Runnable onCancel) {
        restore.onCancel = onCancel;
        host.show(restore, 0);
    }

    /** Back to the sign-in form, optionally with a notice (e.g. why the remembered sign-in did not work). */
    void showLogin(String notice, String email) {
        login.notice(notice);
        if (email != null && !email.isBlank()) {
            login.email.setText(email);
        }
        host.show(context.auth().hasUsers() ? login : register, 0);
        javax.swing.SwingUtilities.invokeLater(() -> (login.email.getText().isEmpty() ? login.email : login.password.field())
                .requestFocusInWindow());
    }

    /** After signing out: a short confirmation instead of a warning. */
    void showSignedOut(String email) {
        showLogin(null, email);
        login.info(I18n.t("logout.done"));
    }

    void showRegister() {
        host.show(register, 1);
    }

    @Override
    public void dispose() {
        if (register instanceof RegisterForm form) {
            form.captcha.ifPresent(CaptchaBox::stop);
        }
        super.dispose();
    }

    private JComponent brand() {
        var panel = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                var g = Theme.smooth(graphics);
                try {
                    g.setColor(Theme.SIDEBAR);
                    g.fillRect(0, 0, getWidth(), getHeight());
                    g.setColor(Theme.alpha(Theme.ACCENT, 18));
                    g.fill(new java.awt.geom.Ellipse2D.Float(getWidth() - 220, getHeight() - 260, 420, 420));
                    g.setColor(Theme.alpha(Theme.ACCENT, 12));
                    g.fill(new java.awt.geom.Ellipse2D.Float(-140, -120, 320, 320));
                } finally {
                    g.dispose();
                }
            }
        };
        panel.setPreferredSize(new Dimension(420, 0));
        panel.setBorder(new EmptyBorder(48, 48, 40, 40));

        var logo = new JLabel(I18n.t("app.name"), new javax.swing.ImageIcon(Theme.icon(36).getScaledInstance(36, 36, Image.SCALE_SMOOTH)), JLabel.LEADING);
        logo.setFont(Theme.SUBTITLE);
        logo.setIconTextGap(12);

        var headline = new JLabel("<html><div style='width:255px'>" + I18n.t("login.headline") + "</div></html>");
        headline.setFont(Theme.DISPLAY);
        headline.setForeground(Theme.TEXT);
        var lead = new JLabel("<html><div style='width:250px'>" + I18n.t("login.lead") + "</div></html>");
        lead.setFont(Theme.BODY.deriveFont(14f));
        lead.setForeground(Theme.TEXT_SECONDARY);

        var features = Theme.panel(null);
        features.setLayout(new BoxLayout(features, BoxLayout.Y_AXIS));
        features.add(feature(Glyph.Kind.CLOCK, I18n.t("login.feature1")));
        features.add(Box.createVerticalStrut(14));
        features.add(feature(Glyph.Kind.SHIELD, I18n.t("login.feature2")));
        features.add(Box.createVerticalStrut(14));
        features.add(feature(Glyph.Kind.SEND, I18n.t("login.feature3")));

        var middle = Theme.panel(null);
        middle.setLayout(new BoxLayout(middle, BoxLayout.Y_AXIS));
        for (var c : new JComponent[]{headline, lead, features}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
        }
        middle.add(Box.createVerticalGlue());
        middle.add(headline);
        middle.add(Box.createVerticalStrut(14));
        middle.add(lead);
        middle.add(Box.createVerticalStrut(34));
        middle.add(features);
        middle.add(Box.createVerticalGlue());

        var footer = new JLabel(I18n.t("login.local"));
        footer.setFont(Theme.CAPTION);
        footer.setForeground(Theme.TEXT_SECONDARY);
        footer.setIcon(new Glyph(Glyph.Kind.LOCK, 12, Theme.TEXT_SECONDARY));
        footer.setIconTextGap(6);

        panel.add(logo, BorderLayout.NORTH);
        panel.add(middle, BorderLayout.CENTER);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private static JComponent feature(Glyph.Kind glyph, String text) {
        var label = new JLabel("<html><div style='width:225px'>" + text + "</div></html>", new Glyph(glyph, 18, Theme.ACCENT), JLabel.LEADING);
        label.setIconTextGap(14);
        label.setFont(Theme.BODY);
        label.setForeground(Theme.TEXT);
        label.setAlignmentX(LEFT_ALIGNMENT);
        return label;
    }

    private JComponent formArea() {
        var language = new JComboBox<>(Language.values());
        language.setSelectedItem(I18n.language());
        language.addActionListener(e -> {
            var selected = (Language) language.getSelectedItem();
            if (selected != null && selected != I18n.language()) {
                context.preferences().language(selected);
                I18n.use(selected);
                onLanguageChanged.run();
            }
        });
        var top = Theme.panel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        top.setBorder(new EmptyBorder(18, 0, 0, 22));
        top.add(language);

        card.setBorder(new EmptyBorder(32, 36, 30, 36));
        card.add(host, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(440, 600));
        var center = Theme.panel(new GridBagLayout());
        center.add(card);

        var area = Theme.panel(new BorderLayout());
        area.add(top, BorderLayout.NORTH);
        area.add(center, BorderLayout.CENTER);
        return area;
    }

    private void shake() {
        if (shake != null) {
            shake.cancel();
        }
        var origin = card.getLocation();
        shake = Animator.run(420, Animator.LINEAR, t -> card.setLocation(
                origin.x + (int) Math.round(Math.sin(t * Math.PI * 6) * 9 * (1 - t)), origin.y), () -> card.setLocation(origin));
    }

    private abstract class AuthForm extends JPanel {
        protected final JLabel error = new JLabel(" ");
        protected final ProgressRing ring = new ProgressRing(18);
        protected final FluentButton submit;

        AuthForm(String submitText) {
            super(new BorderLayout());
            setOpaque(false);
            submit = new FluentButton(submitText, FluentButton.Kind.PRIMARY);
            submit.addActionListener(e -> submit());
            error.setFont(Theme.CAPTION);
            error.setForeground(Theme.NEGATIVE);
            ring.setColor(Theme.ACCENT);
        }

        protected JComponent stack(Component... parts) {
            var panel = Theme.panel(null);
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            for (var part : parts) {
                if (part instanceof JComponent j) {
                    j.setAlignmentX(LEFT_ALIGNMENT);
                    if (!(part instanceof Box.Filler)) {
                        j.setMaximumSize(new Dimension(Integer.MAX_VALUE, j.getPreferredSize().height));
                    }
                }
                panel.add(part);
            }
            return panel;
        }

        protected JLabel title(String text) {
            var label = new JLabel(text);
            label.setFont(Theme.TITLE);
            return label;
        }

        protected JLabel caption(String text) {
            var label = new JLabel(text);
            label.setFont(Theme.CAPTION_STRONG);
            label.setForeground(Theme.TEXT_SECONDARY);
            return label;
        }

        protected JLabel muted(String text) {
            var label = new JLabel("<html><div style='width:330px'>" + text + "</div></html>");
            label.setFont(Theme.BODY);
            label.setForeground(Theme.TEXT_SECONDARY);
            return label;
        }

        protected JComponent actions(FluentButton link) {
            var row = Theme.panel(new BorderLayout());
            var left = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            left.add(submit);
            left.add(Box.createHorizontalStrut(12));
            left.add(ring);
            row.add(left, BorderLayout.WEST);
            row.add(link, BorderLayout.EAST);
            return row;
        }

        protected abstract void submit();

        protected void busy(boolean value) {
            submit.setEnabled(!value);
            ring.spin(value);
            setCursor(value ? java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR) : null);
        }

        protected void fail(String message) {
            error.setText(message);
            shake();
        }

        protected void shakeOnly() {
            shake();
        }
    }

    private final class LoginForm extends AuthForm {
        private final HintField email = new HintField("name@firma.de", 24);
        private final PasswordInput password = new PasswordInput();
        private final JCheckBox remember = new JCheckBox();
        private final JLabel notice = new JLabel();
        private final JLabel caps = new JLabel(" ");
        private final JPanel recent = Theme.panel(null);
        private final javax.swing.Timer countdown = new javax.swing.Timer(1000, e -> countdownTick());
        private long lockedSeconds;

        LoginForm() {
            super(I18n.t("auth.login"));
            email.setText(context.preferences().lastEmail());
            email.getAccessibleContext().setAccessibleName(I18n.t("auth.email"));
            password.field().getAccessibleContext().setAccessibleName(I18n.t("auth.password"));
            var link = new FluentButton(I18n.t("auth.toRegister"), FluentButton.Kind.SUBTLE);
            link.setForeground(Theme.ACCENT_TEXT);
            link.setVisible(selfRegistrationAllowed());
            link.addActionListener(e -> {
                error.setText(" ");
                host.show(register, 1);
            });
            var rules = context.org().security();
            remember.setOpaque(false);
            remember.setFont(Theme.BODY);
            remember.setText(rules.bindToIp() ? I18n.t("auth.rememberIp", rules.rememberDays())
                    : I18n.t("auth.remember", rules.rememberDays()));
            remember.setToolTipText(I18n.t("auth.rememberHint"));
            remember.setSelected(context.preferences().rememberMe());
            remember.setVisible(rules.rememberEnabled());
            notice.setFont(Theme.CAPTION);
            notice.setForeground(Theme.WARNING);
            notice.setIcon(new Glyph(Glyph.Kind.INFO, 14, Theme.WARNING));
            notice.setIconTextGap(8);
            notice.setVerticalTextPosition(JLabel.TOP);
            notice.setVerticalAlignment(JLabel.TOP);
            notice.setVisible(false);
            password.field().addActionListener(e -> submit());
            email.addActionListener(e -> password.field().requestFocusInWindow());
            caps.setFont(Theme.CAPTION);
            caps.setForeground(Theme.WARNING);
            CapsLock.watch(password.field(), caps);
            var forgot = new FluentButton(I18n.t("auth.forgot"), FluentButton.Kind.SUBTLE);
            forgot.setForeground(Theme.ACCENT_TEXT);
            forgot.addActionListener(e -> Dialogs.message(LoginWindow.this, Dialogs.Tone.INFO, I18n.t("auth.forgotTitle"),
                    I18n.t("auth.forgotText")));
            var passwordHead = Theme.panel(new BorderLayout());
            passwordHead.add(caption(I18n.t("auth.password")), BorderLayout.WEST);
            passwordHead.add(forgot, BorderLayout.EAST);
            fillRecent();
            add(stack(title(I18n.t("auth.loginTitle")), Box.createVerticalStrut(6), muted(I18n.t("auth.loginLead")),
                    Box.createVerticalStrut(12), notice, recent, Box.createVerticalStrut(10),
                    caption(I18n.t("auth.email")), Box.createVerticalStrut(6), email,
                    Box.createVerticalStrut(12), passwordHead, Box.createVerticalStrut(4), password, caps,
                    Box.createVerticalStrut(6), remember,
                    Box.createVerticalStrut(6), error, Box.createVerticalStrut(16), actions(link)), BorderLayout.NORTH);
        }

        /** "Continue as …" chips for people who signed in on this computer before. */
        private void fillRecent() {
            recent.removeAll();
            recent.setLayout(new BoxLayout(recent, BoxLayout.Y_AXIS));
            var chips = Theme.panel(null);
            chips.setLayout(new BoxLayout(chips, BoxLayout.X_AXIS));
            chips.setAlignmentX(LEFT_ALIGNMENT);
            var known = context.preferences().recentEmails().stream()
                    .map(mail -> context.auth().users().stream().filter(u -> u.email().equalsIgnoreCase(mail) && u.active())
                            .findFirst().orElse(null))
                    .filter(java.util.Objects::nonNull).toList();
            if (known.size() >= 1 && !(known.size() == 1 && known.get(0).email().equalsIgnoreCase(email.getText()))) {
                var label = caption(I18n.t("auth.recent"));
                label.setAlignmentX(LEFT_ALIGNMENT);
                recent.add(Box.createVerticalStrut(8));
                recent.add(label);
                recent.add(Box.createVerticalStrut(6));
                recent.add(chips);
                recent.add(Box.createVerticalStrut(4));
                for (var user : known.subList(0, Math.min(3, known.size()))) {
                    var first = user.displayName().split("\\s+")[0];
                    var chip = new FluentButton(first, Avatar.of(user.initials(), user.id(), 18), FluentButton.Kind.STANDARD);
                    chip.setToolTipText(user.displayName() + " · " + user.email() + "  —  " + I18n.t("auth.recentRemove"));
                    chip.addActionListener(e -> {
                        email.setText(user.email());
                        error.setText(" ");
                        password.field().requestFocusInWindow();
                    });
                    chip.addMouseListener(new java.awt.event.MouseAdapter() {
                        @Override
                        public void mousePressed(java.awt.event.MouseEvent e) {
                            if (e.isPopupTrigger()) {
                                menu(e);
                            }
                        }

                        @Override
                        public void mouseReleased(java.awt.event.MouseEvent e) {
                            if (e.isPopupTrigger()) {
                                menu(e);
                            }
                        }

                        private void menu(java.awt.event.MouseEvent e) {
                            var popup = new javax.swing.JPopupMenu();
                            var remove = new javax.swing.JMenuItem(I18n.t("auth.recentRemove"));
                            remove.addActionListener(a -> {
                                context.preferences().forgetRecent(user.email());
                                fillRecent();
                                revalidate();
                                repaint();
                            });
                            popup.add(remove);
                            popup.show(chip, e.getX(), e.getY());
                        }
                    });
                    chips.add(chip);
                    chips.add(Box.createHorizontalStrut(6));
                }
            }
            recent.setVisible(recent.getComponentCount() > 0);
            recent.setMaximumSize(new Dimension(Integer.MAX_VALUE, recent.getPreferredSize().height));
        }

        private void startCountdown(long seconds) {
            lockedSeconds = seconds;
            submit.setEnabled(false);
            countdownTick();
            countdown.start();
        }

        private void countdownTick() {
            if (lockedSeconds <= 0) {
                countdown.stop();
                submit.setEnabled(true);
                error.setText(" ");
                return;
            }
            error.setText(I18n.t("auth.lockedCountdown",
                    dev.yooproject.model.Durations.clock(java.time.Duration.ofSeconds(lockedSeconds))));
            lockedSeconds--;
        }

        void info(String text) {
            notice(text);
            notice.setForeground(Theme.POSITIVE);
            notice.setIcon(new Glyph(Glyph.Kind.CHECK, 14, Theme.POSITIVE));
        }

        void notice(String text) {
            boolean show = text != null && !text.isBlank();
            notice.setText(show ? "<html><div style='width:270px'>" + Text.html(text) + "</div></html>" : "");
            notice.setVisible(show);
            notice.setMaximumSize(new Dimension(Integer.MAX_VALUE, notice.getPreferredSize().height));
            notice.setForeground(Theme.WARNING);
            notice.setIcon(new Glyph(Glyph.Kind.INFO, 14, Theme.WARNING));
            revalidate();
        }

        @Override
        public void addNotify() {
            super.addNotify();
            javax.swing.SwingUtilities.invokeLater(() -> (email.getText().isEmpty() ? email : password.field()).requestFocusInWindow());
            getRootPane().setDefaultButton(submit);
        }

        @Override
        protected void submit() {
            if (lockedSeconds > 0) {
                return;
            }
            var address = email.getText();
            var secret = password.password();
            if (address.isBlank() || secret.length == 0) {
                PasswordHasher.wipe(secret);
                fail(I18n.t("error.login.missing"));
                return;
            }
            boolean keep = remember.isVisible() && remember.isSelected();
            context.preferences().rememberMe(remember.isSelected());
            boolean lookup = context.org().security().publicIpLookup();
            busy(true);
            error.setText(" ");
            new SwingWorker<User, Void>() {
                @Override
                protected User doInBackground() throws Exception {
                    var device = DeviceInfo.detect(lookup);
                    try {
                        var user = context.auth().login(address, secret);
                        if (!user.mustChangePassword()) {
                            context.sessions().open(user, SessionRecord.Method.PASSWORD, keep, device);
                        }
                        return user;
                    } catch (AuthException e) {
                        context.sessions().failed(address, e, device);
                        throw e;
                    } finally {
                        PasswordHasher.wipe(secret);
                    }
                }

                @Override
                protected void done() {
                    busy(false);
                    try {
                        var user = get();
                        context.preferences().lastEmail(user.email());
                        context.preferences().rememberRecent(user.email());
                        password.clear();
                        if (user.mustChangePassword()) {
                            forcedChange(user, keep, lookup);
                        } else {
                            onAuthenticated.accept(user);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        password.clear();
                        if (e.getCause() instanceof AuthException auth && auth.getMessage().equals("error.login.locked")) {
                            shakeOnly();
                            startCountdown(((Number) auth.arguments()[0]).longValue());
                        } else {
                            fail(message(e.getCause()));
                        }
                        password.field().requestFocusInWindow();
                    }
                }
            }.execute();
        }

        private void forcedChange(User user, boolean keep, boolean lookup) {
            var chosen = new NewPasswordDialog(LoginWindow.this, user).open();
            if (chosen.isEmpty()) {
                fail(I18n.t("forced.required"));
                return;
            }
            var next = chosen.get();
            busy(true);
            new SwingWorker<User, Void>() {
                @Override
                protected User doInBackground() throws Exception {
                    try {
                        context.auth().completeForcedChange(user.id(), next);
                        var fresh = context.auth().find(user.id()).orElseThrow();
                        context.sessions().open(fresh, SessionRecord.Method.PASSWORD, keep, DeviceInfo.detect(lookup));
                        return fresh;
                    } finally {
                        PasswordHasher.wipe(next);
                    }
                }

                @Override
                protected void done() {
                    busy(false);
                    try {
                        onAuthenticated.accept(get());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        fail(message(e.getCause()));
                    }
                }
            }.execute();
        }
    }

    /** Shown instead of the registration form when the administrator has switched self-registration off. */
    private final class RegistrationClosed extends AuthForm {
        RegistrationClosed() {
            super(I18n.t("auth.toLogin"));
            add(stack(title(I18n.t("auth.registerTitle")), Box.createVerticalStrut(10),
                    muted(I18n.t("auth.registerClosed")), Box.createVerticalStrut(24), submitOnly()), BorderLayout.NORTH);
        }

        private JComponent submitOnly() {
            var row = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            row.add(submit);
            return row;
        }

        @Override
        protected void submit() {
            host.show(login, -1);
        }
    }

    /** "Restoring your session…" with a way out. */
    private final class RestorePanel extends JPanel {
        private Runnable onCancel;
        private final ProgressRing ring = new ProgressRing(28);

        RestorePanel() {
            super(new BorderLayout());
            setOpaque(false);
            var title = new JLabel(I18n.t("auth.restoring"));
            title.setFont(Theme.TITLE);
            var lead = new JLabel("<html><div style='width:330px'>" + Text.html(I18n.t("auth.restoringLead")) + "</div></html>");
            lead.setFont(Theme.BODY);
            lead.setForeground(Theme.TEXT_SECONDARY);
            ring.setColor(Theme.ACCENT);
            var other = new FluentButton(I18n.t("auth.otherAccount"), FluentButton.Kind.SUBTLE);
            other.setForeground(Theme.ACCENT_TEXT);
            other.addActionListener(e -> {
                if (onCancel != null) {
                    onCancel.run();
                }
            });
            var panel = Theme.panel(null);
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            for (var c : new JComponent[]{ring, title, lead, other}) {
                c.setAlignmentX(LEFT_ALIGNMENT);
            }
            panel.add(Box.createVerticalStrut(40));
            panel.add(ring);
            panel.add(Box.createVerticalStrut(20));
            panel.add(title);
            panel.add(Box.createVerticalStrut(8));
            panel.add(lead);
            panel.add(Box.createVerticalStrut(24));
            panel.add(other);
            add(panel, BorderLayout.NORTH);
        }

        @Override
        public void addNotify() {
            super.addNotify();
            ring.spin(true);
        }

        @Override
        public void removeNotify() {
            ring.spin(false);
            super.removeNotify();
        }
    }

    private final class RegisterForm extends AuthForm {
        private final HintField name = new HintField(I18n.t("auth.nameHint"), 24);
        private final HintField email = new HintField("name@firma.de", 24);
        private final PasswordInput password = new PasswordInput();
        private final PasswordInput repeat = new PasswordInput();
        private final StrengthBar strength = new StrengthBar();
        private final java.util.Optional<CaptchaBox> captcha;

        RegisterForm() {
            super(I18n.t("auth.register"));
            var rules = context.org().security();
            captcha = context.auth().hasUsers() && rules.captchaActive()
                    ? java.util.Optional.of(new CaptchaBox(() -> context.org().security(), context.clock(), () -> error.setText(" ")))
                    : java.util.Optional.empty();
            var link = new FluentButton(I18n.t("auth.toLogin"), FluentButton.Kind.SUBTLE);
            link.setForeground(Theme.ACCENT_TEXT);
            link.setVisible(context.auth().hasUsers());
            link.addActionListener(e -> {
                error.setText(" ");
                host.show(login, -1);
            });
            password.field().getDocument().addDocumentListener(new DocumentListener() {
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

                private void update() {
                    var value = password.password();
                    strength.setScore(PasswordPolicy.strength(value));
                    PasswordHasher.wipe(value);
                }
            });
            repeat.field().addActionListener(e -> submit());
            var lead = context.auth().hasUsers() ? I18n.t("auth.registerLead") : I18n.t("auth.firstUser");
            var parts = new java.util.ArrayList<Component>(List.of(title(I18n.t("auth.registerTitle")), Box.createVerticalStrut(6),
                    muted(lead), Box.createVerticalStrut(18), caption(I18n.t("auth.name")), Box.createVerticalStrut(6), name,
                    Box.createVerticalStrut(12), caption(I18n.t("auth.email")), Box.createVerticalStrut(6), email,
                    Box.createVerticalStrut(12), caption(I18n.t("auth.password")), Box.createVerticalStrut(6), password,
                    Box.createVerticalStrut(6), strength,
                    Box.createVerticalStrut(8), caption(I18n.t("auth.repeat")), Box.createVerticalStrut(6), repeat));
            captcha.ifPresent(box -> {
                parts.add(Box.createVerticalStrut(14));
                parts.add(box);
            });
            parts.addAll(List.of(Box.createVerticalStrut(8), error, Box.createVerticalStrut(12), actions(link)));
            add(stack(parts.toArray(Component[]::new)), BorderLayout.NORTH);
        }

        @Override
        public void addNotify() {
            super.addNotify();
            javax.swing.SwingUtilities.invokeLater(name::requestFocusInWindow);
            getRootPane().setDefaultButton(submit);
        }

        @Override
        protected void submit() {
            if (captcha.isPresent() && !captcha.get().passed()) {
                fail(I18n.t("error.captcha.required"));
                captcha.get().requestFocusInWindow();
                return;
            }
            var first = password.password();
            var second = repeat.password();
            if (!Arrays.equals(first, second)) {
                PasswordHasher.wipe(first);
                PasswordHasher.wipe(second);
                fail(I18n.t("error.password.mismatch"));
                return;
            }
            PasswordHasher.wipe(second);
            var displayName = name.getText();
            var address = email.getText();
            var pass = captcha.map(CaptchaBox::pass).orElse(null);
            var rules = context.org().security();
            boolean keep = context.preferences().rememberMe();
            busy(true);
            error.setText(" ");
            new SwingWorker<User, Void>() {
                @Override
                protected User doInBackground() throws Exception {
                    try {
                        var user = context.auth().register(displayName, address, first, rules, pass);
                        context.sessions().open(user, SessionRecord.Method.REGISTERED, keep,
                                DeviceInfo.detect(rules.publicIpLookup()));
                        return user;
                    } finally {
                        PasswordHasher.wipe(first);
                    }
                }

                @Override
                protected void done() {
                    busy(false);
                    try {
                        var user = get();
                        context.preferences().lastEmail(user.email());
                        password.clear();
                        repeat.clear();
                        onAuthenticated.accept(user);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        captcha.ifPresent(CaptchaBox::reset);
                        fail(message(e.getCause()));
                    }
                }
            }.execute();
        }
    }

    private static String message(Throwable error) {
        if (error instanceof AuthException auth) {
            return I18n.t(auth.getMessage(), auth.arguments());
        }
        return Dialogs.error(error);
    }
}
