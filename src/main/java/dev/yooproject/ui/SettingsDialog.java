package dev.yooproject.ui;

import dev.yooproject.delivery.Delivery;
import dev.yooproject.i18n.I18n;
import dev.yooproject.i18n.Language;
import dev.yooproject.model.DeliverySettings;
import dev.yooproject.model.OrgSettings;
import dev.yooproject.model.Preferences;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.security.PasswordPolicy;
import dev.yooproject.service.AuthException;

import javax.swing.Box;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.io.IOException;
import java.time.Duration;
import java.time.YearMonth;
import java.util.concurrent.ExecutionException;

final class SettingsDialog extends FluentDialog {

    record Outcome(boolean rebuild) {
    }

    private final Session session;
    private final AppContext context;
    private final boolean admin;
    private final CardLayout cards = new CardLayout();
    private final JPanel content = Theme.panel(cards);
    private final JLabel error = new JLabel(" ");

    private final JComboBox<Language> language = new JComboBox<>(Language.values());
    private final SwatchPicker accent = new SwatchPicker();
    private final ToggleSwitch overtime;
    private final ToggleSwitch notifications;

    private final JTextField name = new JTextField(24);
    private final JPasswordField currentPassword = new JPasswordField(20);
    private final JPasswordField newPassword = new JPasswordField(20);
    private final JPasswordField repeatPassword = new JPasswordField(20);
    private final StrengthBar strength = new StrengthBar();
    private final JLabel passwordResult = new JLabel(" ");

    private final JTextField company = new JTextField(24);
    private final JSpinner idle = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(10, 0, 240, 1)), 3);
    private final ToggleSwitch autoBreak;
    private final ToggleSwitch autoStop;
    private final JSpinner limit = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(10.0, 1.0, 24.0, 0.5)), 4);

    private final JComboBox<DeliverySettings.Mode> mode = new JComboBox<>(DeliverySettings.Mode.values());
    private final JTextField smtpHost = new JTextField(22);
    private final JSpinner smtpPort = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(587, 1, 65535, 1)), 5);
    private final JComboBox<DeliverySettings.Security> security = new JComboBox<>(DeliverySettings.Security.values());
    private final JTextField smtpUser = new JTextField(22);
    private final JPasswordField smtpPassword = new JPasswordField(22);
    private final JTextField sender = new JTextField(22);
    private final JTextField recipients = new JTextField(22);
    private final JTextField webhook = new JTextField(22);
    private final JPasswordField apiKey = new JPasswordField(22);
    private final JTextField secret = new JTextField(22);
    private final JLabel testResult = new JLabel(" ");
    private final ProgressRing testRing = new ProgressRing(18);
    private final JPanel emailPanel = Theme.panel(new BorderLayout());
    private final ToggleSwitch selfRegistration;
    private final JSpinner rememberDays = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(30, 0, 365, 1)), 4);
    private final ToggleSwitch bindToIp;
    private final ToggleSwitch publicIp;
    private final ToggleSwitch captchaEnabled;
    private final JTextField captchaSiteKey = new JTextField(26);
    private final JPasswordField captchaSecret = new JPasswordField(26);
    private final JSpinner historyDays = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(180, 7, 3650, 1)), 5);
    private final JSpinner autoLock = Spinners.liveCommit(new JSpinner(new SpinnerNumberModel(15, 0, 240, 1)), 4);
    private final JLabel captchaResult = new JLabel(" ");
    private final ProgressRing captchaRing = new ProgressRing(18);
    private dev.yooproject.security.Turnstile.Challenge captchaTest;
    private NavigationRail nav;
    private final JPanel webhookPanel = Theme.panel(new BorderLayout());

    private Outcome outcome;

    SettingsDialog(Component parent, Session session) {
        super(parent, I18n.t("settings.title"));
        this.session = session;
        this.context = session.context();
        this.admin = session.user().isAdmin();
        var prefs = session.sheet().preferences();
        overtime = new ToggleSwitch(prefs.overtimeWarnings());
        notifications = new ToggleSwitch(prefs.notifications());
        var org = context.org();
        autoBreak = new ToggleSwitch(org.autoBreak());
        autoStop = new ToggleSwitch(org.autoStop());
        var sec = org.security();
        selfRegistration = new ToggleSwitch(sec.selfRegistration());
        bindToIp = new ToggleSwitch(sec.bindToIp());
        publicIp = new ToggleSwitch(sec.publicIpLookup());
        captchaEnabled = new ToggleSwitch(sec.captchaEnabled());

        nav = new NavigationRail(item -> cards.show(content, item.id()));
        addSection(nav, "general", Glyph.Kind.SETTINGS, I18n.t("settings.general"), general());
        addSection(nav, "account", Glyph.Kind.USER, I18n.t("settings.account"), account());
        if (admin) {
            addSection(nav, "org", Glyph.Kind.TEAM, I18n.t("settings.org"), organization(org));
            addSection(nav, "delivery", Glyph.Kind.SEND, I18n.t("settings.delivery"), delivery(org.delivery()));
            addSection(nav, "security", Glyph.Kind.SHIELD, I18n.t("settings.security"), security(sec));
        }
        addSection(nav, "about", Glyph.Kind.INFO, I18n.t("settings.about"), about());
        nav.select("general");
        nav.setPreferredSize(new Dimension(200, 420));

        var body = Theme.panel(new BorderLayout(20, 0));
        body.add(nav, BorderLayout.WEST);
        content.setPreferredSize(new Dimension(600, 480));
        body.add(content, BorderLayout.CENTER);

        error.setFont(Theme.CAPTION);
        error.setForeground(Theme.NEGATIVE);
        var save = new FluentButton(I18n.t("common.save"), FluentButton.Kind.PRIMARY);
        save.addActionListener(e -> save());
        var cancel = new FluentButton(I18n.t("common.cancel"), FluentButton.Kind.STANDARD);
        cancel.addActionListener(e -> dispose());
        var buttons = Theme.panel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        buttons.add(save);
        buttons.add(Box.createHorizontalStrut(8));
        buttons.add(cancel);
        var footer = Theme.panel(new BorderLayout());
        footer.add(error, BorderLayout.CENTER);
        footer.add(buttons, BorderLayout.EAST);
        getRootPane().setDefaultButton(save);
        layout(body, footer);
    }

    Outcome open() {
        return open("general");
    }

    Outcome open(String section) {
        nav.select(section);
        cards.show(content, section);
        showDialog();
        return outcome == null ? new Outcome(false) : outcome;
    }

    @Override
    public void dispose() {
        if (captchaTest != null) {
            captchaTest.close();
            captchaTest = null;
        }
        super.dispose();
    }

    private JComponent security(dev.yooproject.model.SecuritySettings sec) {
        rememberDays.setValue(sec.rememberDays());
        historyDays.setValue(sec.historyDays());
        autoLock.setValue(sec.autoLockMinutes());
        captchaSiteKey.setText(sec.captchaSiteKey());
        captchaSecret.setText(sec.captchaSecret());
        var testKeys = new FluentButton(I18n.t("security.testKeys"), FluentButton.Kind.SUBTLE);
        testKeys.addActionListener(e -> {
            captchaSiteKey.setText("1x00000000000000000000AA");
            captchaSecret.setText("1x0000000000000000000000000000000AA");
        });
        var test = new FluentButton(I18n.t("security.captchaTest"), new Glyph(Glyph.Kind.SHIELD, 14), FluentButton.Kind.STANDARD);
        test.addActionListener(e -> testCaptcha());
        var dashboard = new FluentButton(I18n.t("security.dashboard"), FluentButton.Kind.SUBTLE);
        dashboard.addActionListener(e -> Browser.open(java.net.URI.create("https://dash.cloudflare.com/?to=/:account/turnstile")));
        captchaResult.setFont(Theme.CAPTION);
        var testLine = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        testLine.add(test);
        testLine.add(Box.createHorizontalStrut(10));
        testLine.add(captchaRing);
        testLine.add(Box.createHorizontalStrut(6));
        testLine.add(captchaResult);
        return new Form()
                .section(I18n.t("security.registration"))
                .row(I18n.t("security.selfRegistration"), selfRegistration)
                .note(I18n.t("security.selfRegistrationHint"))
                .section(I18n.t("security.sessions"))
                .row(I18n.t("security.rememberDays"), rememberDays, new JLabel(I18n.t("security.days")))
                .note(I18n.t("security.rememberHint"))
                .row(I18n.t("security.bindIp"), bindToIp)
                .note(I18n.t("security.bindIpHint"))
                .row(I18n.t("security.publicIp"), publicIp)
                .note(I18n.t("security.publicIpHint"))
                .row(I18n.t("security.history"), historyDays, new JLabel(I18n.t("security.days")))
                .row(I18n.t("security.autoLock"), autoLock, new JLabel(I18n.t("security.minutes")))
                .note(I18n.t("security.autoLockHint"))
                .section(I18n.t("security.captcha"))
                .note(I18n.t("security.captchaIntro"))
                .row(I18n.t("security.captchaOn"), captchaEnabled)
                .row(I18n.t("security.siteKey"), captchaSiteKey)
                .row(I18n.t("security.secret"), captchaSecret)
                .row("", testKeys, dashboard)
                .full(testLine)
                .note(I18n.t("security.captchaHint"))
                .fill();
    }

    private dev.yooproject.model.SecuritySettings securityFromFields() {
        return new dev.yooproject.model.SecuritySettings(selfRegistration.isSelected(),
                ((Number) rememberDays.getValue()).intValue(), bindToIp.isSelected(), publicIp.isSelected(),
                captchaEnabled.isSelected(), captchaSiteKey.getText(), new String(captchaSecret.getPassword()),
                ((Number) historyDays.getValue()).intValue(), ((Number) autoLock.getValue()).intValue());
    }

    private void testCaptcha() {
        if (captchaTest != null) {
            captchaTest.close();
        }
        var key = captchaSiteKey.getText().strip();
        var secretKey = new String(captchaSecret.getPassword()).strip();
        if (key.isEmpty() || secretKey.isEmpty()) {
            showCaptcha(false, I18n.t("error.security.captchaMissing"));
            return;
        }
        try {
            var texts = new dev.yooproject.security.Turnstile.Texts(I18n.language().locale().getLanguage(),
                    I18n.t("captcha.pageTitle"), I18n.t("captcha.pageLead"), I18n.t("captcha.pageOk"),
                    I18n.t("captcha.pageFail"), I18n.t("captcha.pageExpired"));
            var running = dev.yooproject.security.Turnstile.start(key, secretKey, "register", texts, context.clock());
            captchaTest = running;
            captchaRing.spin(true);
            showCaptcha(true, I18n.t("captcha.waiting"));
            captchaResult.setForeground(Theme.TEXT_SECONDARY);
            running.result().whenComplete((pass, err) -> javax.swing.SwingUtilities.invokeLater(() -> {
                if (running != captchaTest) {
                    return;
                }
                captchaRing.spin(false);
                if (pass != null) {
                    showCaptcha(true, I18n.t("security.captchaOk"));
                } else if (!(err instanceof java.util.concurrent.CancellationException)) {
                    var cause = err instanceof java.util.concurrent.CompletionException c && c.getCause() != null ? c.getCause() : err;
                    var codes = cause instanceof dev.yooproject.security.Turnstile.VerificationException v && !v.codes().isEmpty()
                            ? " (" + String.join(", ", v.codes()) + ")" : "";
                    showCaptcha(false, I18n.t(cause.getMessage()) + codes);
                }
            }));
            if (!Browser.open(running.page())) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(running.page().toString()), null);
                showCaptcha(true, I18n.t("captcha.copied"));
            }
        } catch (IOException | IllegalArgumentException e) {
            captchaRing.spin(false);
            showCaptcha(false, Dialogs.error(e));
        }
    }

    private void showCaptcha(boolean ok, String text) {
        captchaResult.setForeground(ok ? Theme.POSITIVE : Theme.NEGATIVE);
        captchaResult.setText(Theme.fit(text, captchaResult.getFontMetrics(captchaResult.getFont()), 330));
        captchaResult.setToolTipText(text);
    }

    private void addSection(NavigationRail nav, String id, Glyph.Kind glyph, String label, JComponent section) {
        nav.add(new NavigationRail.Item(id, glyph, label, false));
        var scroll = new JScrollPane(section);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        section.setBorder(new EmptyBorder(4, 4, 4, 12));
        content.add(scroll, id);
    }

    private JComponent general() {
        language.setSelectedItem(I18n.language());
        accent.select(Accent.parse(context.preferences().accent()));
        return new Form()
                .section(I18n.t("settings.appearance"))
                .row(I18n.t("settings.language"), language)
                .row(I18n.t("settings.accent"), accent)
                .note(I18n.t("settings.restartHint"))
                .section(I18n.t("settings.notifications"))
                .row(I18n.t("settings.overtime"), overtime)
                .row(I18n.t("settings.popups"), notifications)
                .note(I18n.t("settings.notificationsHint"))
                .fill();
    }

    private JComponent account() {
        var user = session.user();
        name.setText(user.name());
        var email = new JTextField(user.email());
        email.setEditable(false);
        var role = new JLabel(I18n.label(user.role()));
        role.setFont(Theme.BODY_STRONG);
        newPassword.getDocument().addDocumentListener(onChange(() -> strength.setScore(PasswordPolicy.strength(newPassword.getPassword()))));
        var change = new FluentButton(I18n.t("settings.changePassword"), FluentButton.Kind.STANDARD);
        change.addActionListener(e -> changePassword(change));
        passwordResult.setFont(Theme.CAPTION);
        return new Form()
                .section(I18n.t("settings.profile"))
                .row(I18n.t("auth.name"), name)
                .row(I18n.t("auth.email"), email)
                .row(I18n.t("settings.role"), role)
                .section(I18n.t("settings.password"))
                .row(I18n.t("settings.currentPassword"), currentPassword)
                .row(I18n.t("settings.newPassword"), newPassword)
                .row("", strength)
                .row(I18n.t("auth.repeat"), repeatPassword)
                .row("", change)
                .full(passwordResult)
                .fill();
    }

    private JComponent organization(OrgSettings org) {
        company.setText(org.company());
        idle.setValue(org.idleMinutes());
        limit.setValue(org.dailyLimit().toMinutes() / 60.0);
        return new Form()
                .section(I18n.t("settings.company"))
                .row(I18n.t("settings.companyName"), company)
                .section(I18n.t("settings.tracking"))
                .row(I18n.t("settings.idle"), idle, new JLabel(I18n.t("settings.idleUnit")))
                .note(I18n.t("settings.idleHint"))
                .row(I18n.t("settings.autoBreak"), autoBreak)
                .note(I18n.t("settings.autoBreakHint"))
                .row(I18n.t("settings.limit"), limit, new JLabel(I18n.t("contract.hours")))
                .row(I18n.t("settings.autoStop"), autoStop)
                .note(I18n.t("settings.autoStopHint"))
                .fill();
    }

    private JComponent delivery(DeliverySettings d) {
        mode.setSelectedItem(d.mode());
        smtpHost.setText(d.smtpHost());
        smtpPort.setValue(d.smtpPort() == 0 ? 587 : d.smtpPort());
        security.setSelectedItem(d.security());
        smtpUser.setText(d.smtpUser());
        smtpPassword.setText(d.smtpPassword());
        sender.setText(d.sender());
        recipients.setText(d.recipients());
        webhook.setText(d.webhookUrl());
        apiKey.setText(d.apiKey());
        secret.setText(d.signingSecret());
        secret.setEditable(false);

        emailPanel.add(new Form()
                .row(I18n.t("delivery.host"), smtpHost)
                .row(I18n.t("delivery.port"), smtpPort, security)
                .row(I18n.t("delivery.user"), smtpUser)
                .row(I18n.t("delivery.password"), smtpPassword)
                .row(I18n.t("delivery.sender"), sender)
                .row(I18n.t("delivery.recipients"), recipients)
                .note(I18n.t("delivery.recipientsHint")), BorderLayout.CENTER);
        webhookPanel.add(new Form()
                .row(I18n.t("delivery.url"), webhook)
                .row(I18n.t("delivery.apiKey"), apiKey)
                .note(I18n.t("delivery.webhookHint")), BorderLayout.CENTER);
        mode.addActionListener(e -> updateMode());
        security.addActionListener(e -> {
            var value = (DeliverySettings.Security) security.getSelectedItem();
            int port = ((Number) smtpPort.getValue()).intValue();
            if (port == 465 || port == 587 || port == 25) {
                smtpPort.setValue(value == DeliverySettings.Security.SSL ? 465 : value == DeliverySettings.Security.STARTTLS ? 587 : 25);
            }
        });
        updateMode();

        var copy = new FluentButton(I18n.t("common.copy"), FluentButton.Kind.STANDARD);
        copy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(secret.getText()), null));
        var regenerate = new FluentButton(I18n.t("delivery.regenerate"), FluentButton.Kind.SUBTLE);
        regenerate.addActionListener(e -> {
            if (Dialogs.confirm(this, I18n.t("delivery.regenerate"), I18n.t("delivery.regenerateConfirm"), I18n.t("delivery.regenerate"), true)) {
                secret.setText(context.crypto().token(32));
            }
        });
        var test = new FluentButton(I18n.t("delivery.test"), new Glyph(Glyph.Kind.SEND, 14), FluentButton.Kind.STANDARD);
        test.addActionListener(e -> testDelivery(test));
        testResult.setFont(Theme.CAPTION);
        var testLine = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        testLine.add(test);
        testLine.add(Box.createHorizontalStrut(10));
        testLine.add(testRing);
        testLine.add(Box.createHorizontalStrut(6));
        testLine.add(testResult);

        return new Form()
                .section(I18n.t("settings.delivery"))
                .note(I18n.t("delivery.intro"))
                .row(I18n.t("delivery.mode"), mode)
                .full(emailPanel)
                .full(webhookPanel)
                .section(I18n.t("delivery.signing"))
                .note(I18n.t("delivery.signingHint"))
                .row(I18n.t("delivery.secret"), secret)
                .row("", copy, regenerate)
                .full(testLine)
                .fill();
    }

    private JComponent about() {
        var path = new JTextField(context.dataDirectory().toString());
        path.setEditable(false);
        var openFolder = new FluentButton(I18n.t("settings.openFolder"), FluentButton.Kind.STANDARD);
        openFolder.setEnabled(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN));
        openFolder.addActionListener(e -> {
            try {
                Desktop.getDesktop().open(context.dataDirectory().toFile());
            } catch (IOException | RuntimeException ex) {
                error.setText(Dialogs.error(ex));
            }
        });
        var version = new JLabel(I18n.t("app.name") + " 2.5");
        var storageLabel = new JLabel(I18n.t(session.context().storageKind().equals("sqlite")
                ? "settings.storage.sqlite" : "settings.storage.files"));
        storageLabel.setFont(Theme.BODY);
        version.setFont(Theme.SUBTITLE);
        return new Form()
                .full(version)
                .note(I18n.t("settings.aboutText"))
                .section(I18n.t("settings.data"))
                .row(I18n.t("settings.folder"), path)
                .row("", openFolder)
                .row(I18n.t("settings.storage"), storageLabel)
                .note(I18n.t("settings.securityText"))
                .section(I18n.t("settings.licenses"))
                .note(I18n.t("settings.licenseText"))
                .fill();
    }

    private void updateMode() {
        var value = (DeliverySettings.Mode) mode.getSelectedItem();
        emailPanel.setVisible(value == DeliverySettings.Mode.EMAIL);
        webhookPanel.setVisible(value == DeliverySettings.Mode.WEBHOOK);
        content.revalidate();
    }

    private DeliverySettings deliveryFromFields() {
        return new DeliverySettings((DeliverySettings.Mode) mode.getSelectedItem(), smtpHost.getText(),
                ((Number) smtpPort.getValue()).intValue(), (DeliverySettings.Security) security.getSelectedItem(),
                smtpUser.getText(), new String(smtpPassword.getPassword()), sender.getText(), recipients.getText(),
                webhook.getText(), new String(apiKey.getPassword()), secret.getText());
    }

    private OrgSettings orgFromFields() {
        var current = context.org();
        if (!admin) {
            return current;
        }
        return new OrgSettings(company.getText(), ((Number) idle.getValue()).intValue(), autoBreak.isSelected(),
                autoStop.isSelected(), Duration.ofMinutes(Math.round(((Number) limit.getValue()).doubleValue() * 60)),
                deliveryFromFields(), securityFromFields());
    }

    private void testDelivery(FluentButton button) {
        DeliverySettings settings;
        try {
            settings = deliveryFromFields();
        } catch (IllegalArgumentException e) {
            showTest(false, Dialogs.error(e));
            return;
        }
        var sender = Delivery.sender(settings);
        if (sender.isEmpty()) {
            showTest(false, I18n.t("delivery.disabled"));
            return;
        }
        var org = context.org().withDelivery(settings);
        var report = context.reports().build(session.user(), session.sheet(), YearMonth.now(context.clock()), org);
        button.setEnabled(false);
        testRing.spin(true);
        testResult.setText(" ");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                sender.get().send(report);
                return null;
            }

            @Override
            protected void done() {
                button.setEnabled(true);
                testRing.spin(false);
                try {
                    get();
                    showTest(true, I18n.t("delivery.testOk"));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    showTest(false, Dialogs.error(e.getCause()));
                }
            }
        }.execute();
    }

    private void showTest(boolean ok, String text) {
        testResult.setForeground(ok ? Theme.POSITIVE : Theme.NEGATIVE);
        testResult.setText(Theme.fit(text, testResult.getFontMetrics(testResult.getFont()), 300));
        testResult.setToolTipText(text);
    }

    private void changePassword(FluentButton button) {
        var current = currentPassword.getPassword();
        var next = newPassword.getPassword();
        var repeat = repeatPassword.getPassword();
        if (!java.util.Arrays.equals(next, repeat)) {
            passwordResult.setForeground(Theme.NEGATIVE);
            passwordResult.setText(I18n.t("error.password.mismatch"));
            PasswordHasher.wipe(current);
            PasswordHasher.wipe(next);
            PasswordHasher.wipe(repeat);
            return;
        }
        PasswordHasher.wipe(repeat);
        button.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                try {
                    context.auth().changePassword(session.user().id(), current, next);
                } finally {
                    PasswordHasher.wipe(current);
                    PasswordHasher.wipe(next);
                }
                return null;
            }

            @Override
            protected void done() {
                button.setEnabled(true);
                try {
                    get();
                    currentPassword.setText("");
                    newPassword.setText("");
                    repeatPassword.setText("");
                    passwordResult.setForeground(Theme.POSITIVE);
                    passwordResult.setText(I18n.t("settings.passwordChanged"));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    passwordResult.setForeground(Theme.NEGATIVE);
                    var cause = e.getCause();
                    passwordResult.setText(cause instanceof AuthException a
                            ? I18n.t(a.getMessage(), a.arguments()) : Dialogs.error(cause));
                }
            }
        }.execute();
    }

    private void save() {
        OrgSettings org;
        try {
            org = orgFromFields();
        } catch (IllegalArgumentException e) {
            error.setText(Dialogs.error(e));
            return;
        }
        try {
            session.sheet().updatePreferences(new Preferences(overtime.isSelected(), notifications.isSelected()));
            if (!name.getText().strip().equals(session.user().name()) && !name.getText().isBlank()) {
                context.auth().rename(session.user().id(), name.getText().strip());
            }
            if (admin && !org.equals(context.org())) {
                context.updateOrg(org);
            }
        } catch (AuthException e) {
            error.setText(I18n.t(e.getMessage(), e.arguments()));
            return;
        } catch (IOException e) {
            error.setText(Dialogs.error(e));
            return;
        }
        var nextLanguage = (Language) language.getSelectedItem();
        var nextAccent = accent.selected();
        boolean rebuild = nextLanguage != I18n.language() || nextAccent != Accent.parse(context.preferences().accent());
        context.preferences().language(nextLanguage);
        context.preferences().accent(nextAccent.name());
        outcome = new Outcome(rebuild);
        dispose();
    }

    private static DocumentListener onChange(Runnable action) {
        return new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                action.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                action.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                action.run();
            }
        };
    }

    private static final class SwatchPicker extends JComponent {
        private static final int SIZE = 26;
        private static final int GAP = 10;
        private Accent selected = Accent.CLAY;

        SwatchPicker() {
            setOpaque(false);
            setFocusable(true);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    int index = e.getX() / (SIZE + GAP);
                    if (index >= 0 && index < Accent.values().length) {
                        select(Accent.values()[index]);
                    }
                }
            });
        }

        void select(Accent accent) {
            selected = accent;
            setToolTipText(I18n.label(accent));
            repaint();
        }

        Accent selected() {
            return selected;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(Accent.values().length * (SIZE + GAP), SIZE + 6);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Theme.smooth(graphics);
            try {
                int x = 3;
                for (var accent : Accent.values()) {
                    if (accent == selected) {
                        g.setColor(accent.color());
                        g.setStroke(new java.awt.BasicStroke(2f));
                        g.draw(new Ellipse2D.Float(x - 2.5f, 0.5f, SIZE + 3, SIZE + 3));
                    }
                    g.setColor(accent.color());
                    g.fill(new Ellipse2D.Float(x + 1, 3, SIZE - 3, SIZE - 3));
                    x += SIZE + GAP;
                }
            } finally {
                g.dispose();
            }
        }
    }
}
