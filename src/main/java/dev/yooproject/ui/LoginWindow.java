package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.i18n.Language;
import dev.yooproject.model.User;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.security.PasswordPolicy;
import dev.yooproject.service.AuthException;

import javax.swing.Box;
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
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class LoginWindow extends JFrame {

    private final AppContext context;
    private final Consumer<User> onAuthenticated;
    private final Runnable onLanguageChanged;
    private final PageHost host = new PageHost();
    private final Card card = new Card(new BorderLayout());
    private final JPanel login;
    private final JPanel register;
    private Animator.Animation shake;

    LoginWindow(AppContext context, Consumer<User> onAuthenticated, Runnable onLanguageChanged, Runnable onExit) {
        super(I18n.t("app.name"));
        this.context = context;
        this.onAuthenticated = onAuthenticated;
        this.onLanguageChanged = onLanguageChanged;
        this.login = new LoginForm();
        this.register = new RegisterForm();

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
        setMinimumSize(new Dimension(920, 620));
        setSize(1040, 680);
        setLocationRelativeTo(null);
        host.show(context.auth().hasUsers() ? login : register, 0);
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
        card.setPreferredSize(new Dimension(420, 500));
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
    }

    private final class LoginForm extends AuthForm {
        private final HintField email = new HintField("name@firma.de", 24);
        private final PasswordInput password = new PasswordInput();

        LoginForm() {
            super(I18n.t("auth.login"));
            email.setText(context.preferences().lastEmail());
            var link = new FluentButton(I18n.t("auth.toRegister"), FluentButton.Kind.SUBTLE);
            link.setForeground(Theme.ACCENT_TEXT);
            link.addActionListener(e -> {
                error.setText(" ");
                host.show(register, 1);
            });
            password.field().addActionListener(e -> submit());
            email.addActionListener(e -> password.field().requestFocusInWindow());
            add(stack(title(I18n.t("auth.loginTitle")), Box.createVerticalStrut(6), muted(I18n.t("auth.loginLead")),
                    Box.createVerticalStrut(26), caption(I18n.t("auth.email")), Box.createVerticalStrut(6), email,
                    Box.createVerticalStrut(16), caption(I18n.t("auth.password")), Box.createVerticalStrut(6), password,
                    Box.createVerticalStrut(10), error, Box.createVerticalStrut(18), actions(link)), BorderLayout.NORTH);
        }

        @Override
        public void addNotify() {
            super.addNotify();
            javax.swing.SwingUtilities.invokeLater(() -> (email.getText().isEmpty() ? email : password.field()).requestFocusInWindow());
            getRootPane().setDefaultButton(submit);
        }

        @Override
        protected void submit() {
            var address = email.getText();
            var secret = password.password();
            if (address.isBlank() || secret.length == 0) {
                fail(I18n.t("error.login.missing"));
                return;
            }
            busy(true);
            error.setText(" ");
            new SwingWorker<User, Void>() {
                @Override
                protected User doInBackground() throws Exception {
                    try {
                        return context.auth().login(address, secret);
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
                        password.clear();
                        onAuthenticated.accept(user);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        password.clear();
                        fail(message(e.getCause()));
                    }
                }
            }.execute();
        }
    }

    private final class RegisterForm extends AuthForm {
        private final HintField name = new HintField(I18n.t("auth.nameHint"), 24);
        private final HintField email = new HintField("name@firma.de", 24);
        private final PasswordInput password = new PasswordInput();
        private final PasswordInput repeat = new PasswordInput();
        private final StrengthBar strength = new StrengthBar();

        RegisterForm() {
            super(I18n.t("auth.register"));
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
            add(stack(title(I18n.t("auth.registerTitle")), Box.createVerticalStrut(6), muted(lead),
                    Box.createVerticalStrut(20), caption(I18n.t("auth.name")), Box.createVerticalStrut(6), name,
                    Box.createVerticalStrut(12), caption(I18n.t("auth.email")), Box.createVerticalStrut(6), email,
                    Box.createVerticalStrut(12), caption(I18n.t("auth.password")), Box.createVerticalStrut(6), password,
                    Box.createVerticalStrut(6), strength,
                    Box.createVerticalStrut(8), caption(I18n.t("auth.repeat")), Box.createVerticalStrut(6), repeat,
                    Box.createVerticalStrut(8), error, Box.createVerticalStrut(14), actions(link)), BorderLayout.NORTH);
        }

        @Override
        public void addNotify() {
            super.addNotify();
            javax.swing.SwingUtilities.invokeLater(name::requestFocusInWindow);
            getRootPane().setDefaultButton(submit);
        }

        @Override
        protected void submit() {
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
            busy(true);
            error.setText(" ");
            new SwingWorker<User, Void>() {
                @Override
                protected User doInBackground() throws Exception {
                    try {
                        return context.auth().register(displayName, address, first);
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
