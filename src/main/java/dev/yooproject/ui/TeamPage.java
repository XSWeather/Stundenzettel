package dev.yooproject.ui;

import dev.yooproject.export.ReportService;
import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.model.MonthStatus;
import dev.yooproject.model.Role;
import dev.yooproject.model.User;
import dev.yooproject.service.AuthException;
import dev.yooproject.service.AuthService;
import dev.yooproject.service.Timesheet;
import dev.yooproject.storage.StorageException;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

final class TeamPage extends Page {

    private static final Logger LOG = Logger.getLogger(TeamPage.class.getName());
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    record Row(User user, String clock, Duration worked, Duration balance, MonthStatus status, String error) {
    }

    private final AppContext context;
    private final User admin;
    private final Timesheet ownSheet;
    private final Toaster toaster;
    private final Consumer<User> onOpen;
    private final Consumer<User> onSessions;
    private final Model model = new Model();
    private final JTable table = new JTable(model);
    private final JLabel subtitle = new JLabel(" ");
    private final ProgressRing ring = new ProgressRing(20);
    private final FluentButton open = new FluentButton(I18n.t("team.open"), new Glyph(Glyph.Kind.CALENDAR, 14), FluentButton.Kind.PRIMARY);
    private final FluentButton contract = new FluentButton(I18n.t("team.contract"), FluentButton.Kind.STANDARD);
    private final FluentButton reset = new FluentButton(I18n.t("team.resetPassword"), FluentButton.Kind.STANDARD);
    private final FluentButton toggle = new FluentButton(I18n.t("team.deactivate"), FluentButton.Kind.STANDARD);
    private final FluentButton role = new FluentButton(I18n.t("team.makeAdmin"), FluentButton.Kind.STANDARD);
    private final FluentButton sessions = new FluentButton(I18n.t("team.sessions"), new Glyph(Glyph.Kind.HISTORY, 14), FluentButton.Kind.STANDARD);

    TeamPage(AppContext context, User admin, Timesheet ownSheet, Toaster toaster, Consumer<User> onOpen,
             Consumer<User> onSessions) {
        super(new BorderLayout(0, 16));
        this.context = context;
        this.admin = admin;
        this.ownSheet = ownSheet;
        this.toaster = toaster;
        this.onOpen = onOpen;
        this.onSessions = onSessions;

        var title = new JLabel(I18n.t("team.title"));
        title.setFont(Theme.TITLE);
        subtitle.setFont(Theme.BODY);
        subtitle.setForeground(Theme.TEXT_SECONDARY);
        var titles = Theme.panel(new BorderLayout(0, 4));
        titles.add(title, BorderLayout.NORTH);
        titles.add(subtitle, BorderLayout.SOUTH);

        var verify = new FluentButton(I18n.t("team.verify"), new Glyph(Glyph.Kind.SHIELD, 14), FluentButton.Kind.STANDARD);
        verify.addActionListener(e -> verifyReport());
        var refresh = new FluentButton(I18n.t("common.refresh"), FluentButton.Kind.SUBTLE);
        refresh.addActionListener(e -> reload());
        var right = Box.createHorizontalBox();
        right.add(ring);
        right.add(Box.createHorizontalStrut(10));
        right.add(refresh);
        right.add(Box.createHorizontalStrut(8));
        right.add(verify);
        var add = new FluentButton(I18n.t("team.add"), new Glyph(Glyph.Kind.PLUS, 14), FluentButton.Kind.PRIMARY);
        add.addActionListener(e -> addEmployee());
        right.add(Box.createHorizontalStrut(8));
        right.add(add);

        var header = Theme.panel(new BorderLayout());
        header.add(titles, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        table.setRowHeight(48);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new Renderer());
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setDefaultRenderer(new HeaderRenderer());
        int[] widths = {260, 120, 150, 100, 100, 130};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.rowAtPoint(e.getPoint()) >= 0) {
                    openSelected();
                }
            }
        });

        var card = new Card(new BorderLayout(0, 14));
        var scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        card.add(scroll, BorderLayout.CENTER);

        open.addActionListener(e -> openSelected());
        contract.addActionListener(e -> editContract());
        reset.addActionListener(e -> resetPassword());
        toggle.addActionListener(e -> toggleActive());
        role.addActionListener(e -> toggleRole());
        sessions.addActionListener(e -> {
            var row = selected();
            if (row != null) {
                onSessions.accept(row.user());
            }
        });
        var actions = Box.createHorizontalBox();
        for (var button : List.of(open, contract, reset, toggle, role, sessions)) {
            actions.add(button);
            actions.add(Box.createHorizontalStrut(8));
        }
        card.add(actions, BorderLayout.SOUTH);
        add(card, BorderLayout.CENTER);
        updateButtons();
    }

    @Override
    void activated() {
        reload();
    }

    void reload() {
        ring.spin(true);
        var month = YearMonth.now(context.clock());
        var users = context.auth().users();
        new SwingWorker<List<Row>, Void>() {
            @Override
            protected List<Row> doInBackground() {
                var rows = new ArrayList<Row>(users.size());
                for (var user : users) {
                    try {
                        var sheet = new Timesheet(context.repository().loadAccount(user.id()), admin.email(), true, context.clock());
                        var today = sheet.today();
                        var totals = sheet.summarize(month.atDay(1), today);
                        var clock = sheet.clockState().map(s -> (s.isPaused() ? I18n.t("clock.status.PAUSED")
                                : I18n.t("clock.status.RUNNING")) + " · " + I18n.t("clock.since", HM.format(s.start()))).orElse("");
                        rows.add(new Row(user, clock, totals.worked(), sheet.accountBalance(today), sheet.status(month), null));
                    } catch (StorageException e) {
                        LOG.log(Level.WARNING, "Account of " + user.email() + " unreadable", e);
                        rows.add(new Row(user, "", Duration.ZERO, Duration.ZERO, MonthStatus.OPEN, Dialogs.error(e)));
                    }
                }
                return rows;
            }

            @Override
            protected void done() {
                ring.spin(false);
                try {
                    model.set(get());
                    long active = model.rows.stream().filter(r -> !r.clock().isEmpty()).count();
                    subtitle.setText(I18n.t("team.subtitle", model.rows.size(), active, I18n.monthYear(month)));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    toaster.show(Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e.getCause()));
                }
                updateButtons();
            }
        }.execute();
    }

    private Row selected() {
        int row = table.getSelectedRow();
        return row < 0 ? null : model.rows.get(table.convertRowIndexToModel(row));
    }

    private void updateButtons() {
        var row = selected();
        boolean any = row != null;
        boolean self = any && row.user().id().equals(admin.id());
        open.setEnabled(any && row.error() == null && !self);
        contract.setEnabled(any && row.error() == null);
        reset.setEnabled(any && !self);
        toggle.setEnabled(any && !self);
        role.setEnabled(any && !self);
        sessions.setEnabled(any);
        toggle.setText(any && !row.user().active() ? I18n.t("team.activate") : I18n.t("team.deactivate"));
        role.setText(any && row.user().isAdmin() ? I18n.t("team.removeAdmin") : I18n.t("team.makeAdmin"));
    }

    /** Creates an account with a one-time password that must be changed at the first sign-in. */
    void addEmployee() {
        new NewEmployeeDialog(this).open().ifPresent(draft -> {
            try {
                var temp = context.auth().createUser(draft.name(), draft.email(), draft.role());
                var user = context.auth().users().stream().filter(u -> u.email().equals(AuthService.normalize(draft.email())))
                        .findFirst().orElseThrow();
                reload();
                new TempPasswordDialog(this, user, temp).showDialog();
            } catch (AuthException e) {
                Dialogs.message(this, Dialogs.Tone.ERROR, I18n.t("team.add"), I18n.t(e.getMessage(), e.arguments()));
            } catch (IOException e) {
                toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
            }
        });
    }

    private record Draft(String name, String email, Role role) {
    }

    private static final class NewEmployeeDialog extends FormDialog<Draft> {
        private final javax.swing.JTextField name = new javax.swing.JTextField(24);
        private final javax.swing.JTextField email = new javax.swing.JTextField(24);
        private final javax.swing.JComboBox<Role> role = new javax.swing.JComboBox<>(Role.values());

        NewEmployeeDialog(Component parent) {
            super(parent, I18n.t("team.add"), I18n.t("team.create"));
            role.setSelectedItem(Role.EMPLOYEE);
            role.setRenderer(new javax.swing.DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                                                              boolean selected, boolean focus) {
                    return super.getListCellRendererComponent(list, value instanceof Role r ? I18n.label(r) : value,
                            index, selected, focus);
                }
            });
            javax.swing.event.DocumentListener listener = new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    revalidateInput();
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    revalidateInput();
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    revalidateInput();
                }
            };
            name.getDocument().addDocumentListener(listener);
            email.getDocument().addDocumentListener(listener);
            build(new Form()
                    .note(I18n.t("team.addHint"))
                    .row(I18n.t("auth.name"), name)
                    .row(I18n.t("auth.email"), email)
                    .row(I18n.t("settings.role"), role));
        }

        @Override
        protected Draft collect() {
            if (name.getText().isBlank()) {
                throw new IllegalArgumentException("error.name.required");
            }
            if (!AuthService.isValidEmail(email.getText())) {
                throw new IllegalArgumentException("error.email.invalid");
            }
            return new Draft(name.getText(), email.getText(), (Role) role.getSelectedItem());
        }
    }

    private void openSelected() {
        var row = selected();
        if (row != null && row.error() == null && !row.user().id().equals(admin.id())) {
            onOpen.accept(row.user());
        }
    }

    private void editContract() {
        var row = selected();
        if (row == null) {
            return;
        }
        try {
            boolean self = row.user().id().equals(admin.id());
            var sheet = self ? ownSheet
                    : new Timesheet(context.repository().loadAccount(row.user().id()), admin.email(), true, context.clock());
            new ContractDialog(this, row.user().displayName(), sheet.contract()).open().ifPresent(next -> {
                sheet.updateContract(next);
                if (self) {
                    toaster.show(Dialogs.Tone.SUCCESS, I18n.t("team.contractSaved"), row.user().displayName());
                    reload();
                    return;
                }
                try {
                    context.repository().saveAccount(row.user().id(), sheet.snapshot());
                    toaster.show(Dialogs.Tone.SUCCESS, I18n.t("team.contractSaved"), row.user().displayName());
                    reload();
                } catch (IOException e) {
                    toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
                }
            });
        } catch (StorageException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
        }
    }

    private void resetPassword() {
        var row = selected();
        if (row == null || !Dialogs.confirm(this, I18n.t("team.resetPassword"),
                I18n.t("team.resetConfirm", row.user().displayName()), I18n.t("team.resetPassword"), true)) {
            return;
        }
        try {
            var temp = context.auth().resetPassword(row.user().id());
            new TempPasswordDialog(this, row.user(), temp).showDialog();
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
        }
    }

    private void toggleActive() {
        var row = selected();
        if (row == null) {
            return;
        }
        try {
            context.auth().setActive(row.user().id(), !row.user().active());
            reload();
        } catch (AuthException | IOException e) {
            toaster.show(Dialogs.Tone.WARNING, I18n.t("error.action.title"), Dialogs.error(e));
        }
    }

    private void toggleRole() {
        var row = selected();
        if (row == null) {
            return;
        }
        try {
            context.auth().setRole(row.user().id(), row.user().isAdmin() ? Role.EMPLOYEE : Role.ADMIN);
            reload();
        } catch (AuthException | IOException e) {
            toaster.show(Dialogs.Tone.WARNING, I18n.t("error.action.title"), Dialogs.error(e));
        }
    }

    private void verifyReport() {
        var dialog = new FileDialog((Frame) javax.swing.SwingUtilities.getWindowAncestor(this), I18n.t("team.verify"), FileDialog.LOAD);
        dialog.setFile("*.json");
        dialog.setVisible(true);
        if (dialog.getFile() == null) {
            return;
        }
        var file = Path.of(dialog.getDirectory(), dialog.getFile());
        try {
            if (Files.size(file) > 20 * 1024 * 1024) {
                throw new IOException(I18n.t("verify.tooLarge"));
            }
            var result = ReportService.verify(Files.readString(file, StandardCharsets.UTF_8), context.org().delivery().signingSecret());
            var lines = new ArrayList<String>();
            lines.add(I18n.t(result.reason()));
            if (!result.payload().isEmpty()) {
                lines.add("");
                lines.addAll(ReportService.summaryLines(result.payload()));
            }
            Dialogs.message(this, result.valid() ? Dialogs.Tone.SUCCESS : Dialogs.Tone.ERROR, I18n.t("team.verify"),
                    String.join("\n", lines));
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.action.title"), Dialogs.error(e));
        }
    }

    private static final class Model extends AbstractTableModel {
        private static final String[] COLUMNS = {"team.col.name", "team.col.role", "team.col.now", "team.col.worked",
                "team.col.balance", "team.col.month"};
        private List<Row> rows = List.of();

        void set(List<Row> next) {
            rows = List.copyOf(next);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return I18n.t(COLUMNS[column]);
        }

        @Override
        public Object getValueAt(int row, int column) {
            return rows.get(row);
        }
    }

    private static final class Renderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int r, int column) {
            super.getTableCellRendererComponent(table, "", selected, false, r, column);
            var row = (Row) value;
            setBorder(new EmptyBorder(0, 12, 0, 12));
            setIcon(null);
            setFont(Theme.BODY);
            setForeground(row.user().active() ? Theme.TEXT : Theme.TEXT_DISABLED);
            setHorizontalAlignment(SwingConstants.LEADING);
            if (!selected) {
                setBackground(Theme.SURFACE);
            }
            switch (column) {
                case 0 -> {
                    setIcon(Avatar.of(row.user().initials(), row.user().id(), 32));
                    setIconTextGap(12);
                    setText("<html><b>" + escape(row.user().displayName()) + "</b><br><span style='color:"
                            + Theme.hex(Theme.TEXT_SECONDARY) + "'>" + escape(row.user().email()) + "</span></html>");
                }
                case 1 -> setText(I18n.label(row.user().role()) + (row.user().active() ? "" : " · " + I18n.t("team.inactive")));
                case 2 -> {
                    setText(row.error() != null ? row.error() : row.clock().isEmpty() ? "–" : row.clock());
                    if (row.error() != null) {
                        setForeground(Theme.NEGATIVE);
                    } else if (!row.clock().isEmpty()) {
                        setIcon(new Dot(row.clock().startsWith(I18n.t("clock.status.PAUSED")) ? Theme.WARNING : Theme.POSITIVE, 8));
                        setIconTextGap(8);
                    }
                }
                case 3 -> {
                    setText(Durations.format(row.worked()) + " h");
                    setHorizontalAlignment(SwingConstants.TRAILING);
                }
                case 4 -> {
                    setText(Durations.signed(row.balance()) + " h");
                    setHorizontalAlignment(SwingConstants.TRAILING);
                    setForeground(row.balance().isNegative() ? Theme.NEGATIVE : row.balance().isZero() ? Theme.TEXT : Theme.POSITIVE);
                }
                default -> setText(I18n.label(row.status()));
            }
            return this;
        }

        private static String escape(String text) {
            return dev.yooproject.model.Text.html(text);
        }
    }

    private static final class HeaderRenderer extends DefaultTableCellRenderer {
        HeaderRenderer() {
            setOpaque(true);
            setFont(Theme.CAPTION_STRONG);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.STROKE),
                    new EmptyBorder(10, 12, 10, 12)));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            setText(value == null ? "" : value.toString());
            setBackground(Theme.SURFACE);
            setForeground(Theme.TEXT_SECONDARY);
            setHorizontalAlignment(column == 3 || column == 4 ? SwingConstants.TRAILING : SwingConstants.LEADING);
            return this;
        }
    }
}
