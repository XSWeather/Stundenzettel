package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.model.SessionRecord;
import dev.yooproject.model.Text;
import dev.yooproject.model.User;
import dev.yooproject.security.DeviceInfo;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComboBox;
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
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Session history: every sign-in with time, method, device and IP address, including failed attempts.
 * Open sessions can be ended here, which also cancels "stay signed in" on that device.
 */
final class SessionsPage extends Page {

    private enum Filter { ALL, OPEN, FAILED }

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd.MM.yy  HH:mm");

    private final AppContext context;
    private final User user;
    private final Toaster toaster;
    private final boolean admin;
    private final Runnable onLogout;
    private final Model model;
    private final JTable table;
    private final JLabel subtitle = new JLabel(" ");
    private final JLabel device = new JLabel(" ");
    private final JComboBox<String> filter = new JComboBox<>();
    private final JComboBox<Choice> person = new JComboBox<>();
    private final FluentButton end = new FluentButton(I18n.t("sessions.end"), new Glyph(Glyph.Kind.LOGOUT, 14), FluentButton.Kind.STANDARD);
    private final FluentButton endOthers = new FluentButton(I18n.t("sessions.endOthers"), FluentButton.Kind.STANDARD);
    private final FluentButton endAll = new FluentButton(I18n.t("sessions.endAllOfUser"), FluentButton.Kind.DANGER);
    private Map<String, String> names = Map.of();
    private boolean updating;

    private record Choice(String id, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    SessionsPage(AppContext context, User user, Toaster toaster, Runnable onLogout) {
        super(new BorderLayout(0, 16));
        this.context = context;
        this.user = user;
        this.toaster = toaster;
        this.admin = user.isAdmin();
        this.onLogout = onLogout;
        this.model = new Model();
        this.table = new JTable(model);

        var title = new JLabel(I18n.t("sessions.title"));
        title.setFont(Theme.TITLE);
        subtitle.setFont(Theme.BODY);
        subtitle.setForeground(Theme.TEXT_SECONDARY);
        var titles = Theme.panel(new BorderLayout(0, 4));
        titles.add(title, BorderLayout.NORTH);
        titles.add(subtitle, BorderLayout.SOUTH);
        var refresh = new FluentButton(I18n.t("common.refresh"), FluentButton.Kind.SUBTLE);
        refresh.addActionListener(e -> reload());
        var header = Theme.panel(new BorderLayout());
        header.add(titles, BorderLayout.WEST);
        header.add(refresh, BorderLayout.EAST);

        device.setFont(Theme.CAPTION);
        device.setForeground(Theme.TEXT_SECONDARY);
        device.setIcon(new Glyph(Glyph.Kind.DEVICE, 14, Theme.TEXT_SECONDARY));
        device.setIconTextGap(8);
        var north = Theme.panel(new BorderLayout(0, 8));
        north.add(header, BorderLayout.NORTH);
        north.add(device, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        for (var f : Filter.values()) {
            filter.addItem(I18n.t("sessions.filter." + f.name()));
        }
        filter.addActionListener(e -> {
            if (!updating) {
                reload();
            }
        });
        person.addActionListener(e -> {
            if (!updating) {
                reload();
            }
        });

        table.setRowHeight(46);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new Renderer());
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setDefaultRenderer(new HeaderRenderer());
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        table.getAccessibleContext().setAccessibleName(I18n.t("sessions.title"));
        int[] widths = admin ? new int[]{200, 190, 120, 180, 150, 180, 150} : new int[]{200, 130, 200, 160, 200, 160};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        var tools = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        tools.add(filter);
        if (admin) {
            tools.add(Box.createHorizontalStrut(8));
            tools.add(person);
        }
        var scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createEmptyBorder());

        end.addActionListener(e -> endSelected());
        endOthers.addActionListener(e -> endOthers());
        endAll.addActionListener(e -> endAllOfUser());
        var actions = Theme.panel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        actions.add(end);
        actions.add(Box.createHorizontalStrut(8));
        actions.add(endOthers);
        if (admin) {
            actions.add(Box.createHorizontalStrut(8));
            actions.add(endAll);
        }

        var card = new Card(new BorderLayout(0, 12));
        card.add(tools, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);
        card.add(actions, BorderLayout.SOUTH);
        add(card, BorderLayout.CENTER);
        updateButtons();
    }

    @Override
    void activated() {
        updating = true;
        try {
            var users = context.auth().users();
            var map = new HashMap<String, String>();
            users.forEach(u -> map.put(u.id(), u.displayName()));
            names = map;
            if (admin) {
                var keep = person.getSelectedItem() instanceof Choice c ? c.id() : "";
                person.removeAllItems();
                person.addItem(new Choice("", I18n.t("sessions.everyone")));
                users.forEach(u -> person.addItem(new Choice(u.id(), u.displayName())));
                for (int i = 0; i < person.getItemCount(); i++) {
                    if (person.getItemAt(i).id().equals(keep)) {
                        person.setSelectedIndex(i);
                    }
                }
            }
        } finally {
            updating = false;
        }
        reload();
    }

    /** Admin: show the sessions of one person (from the team page). */
    void showUser(String userId) {
        activated();
        for (int i = 0; i < person.getItemCount(); i++) {
            if (person.getItemAt(i).id().equals(userId)) {
                person.setSelectedIndex(i);
            }
        }
    }

    void reload() {
        var mode = Filter.values()[Math.max(0, filter.getSelectedIndex())];
        String who = admin ? (person.getSelectedItem() instanceof Choice c && !c.id().isEmpty() ? c.id() : null) : user.id();
        var now = Instant.now(context.clock());
        var current = context.sessions().currentId();
        var rows = new ArrayList<SessionRecord>();
        for (var r : context.sessions().history(who)) {
            boolean pass = switch (mode) {
                case ALL -> true;
                case OPEN -> r.isOpen(now);
                case FAILED -> r.method() == SessionRecord.Method.FAILED;
            };
            if (pass) {
                rows.add(r);
            }
        }
        model.set(rows, now, current);
        long open = rows.stream().filter(r -> r.isOpen(now)).count();
        long failed = rows.stream().filter(r -> r.method() == SessionRecord.Method.FAILED).count();
        var rules = context.org().security();
        var remember = rules.rememberEnabled()
                ? I18n.t(rules.bindToIp() ? "sessions.rememberIp" : "sessions.remember", rules.rememberDays())
                : I18n.t("sessions.rememberOff");
        subtitle.setText(I18n.t("sessions.subtitle", rows.size(), open, failed) + "  ·  " + remember);
        updateButtons();
        detectDevice();
    }

    private void detectDevice() {
        boolean lookup = context.org().security().publicIpLookup();
        new SwingWorker<DeviceInfo, Void>() {
            @Override
            protected DeviceInfo doInBackground() {
                return DeviceInfo.detect(lookup);
            }

            @Override
            protected void done() {
                try {
                    var info = get();
                    var ips = info.describeIps();
                    device.setText(I18n.t("sessions.thisDevice", info.host().isEmpty() ? "?" : info.host(), info.os(),
                            ips.isEmpty() ? I18n.t("sessions.offline") : ips));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    device.setText(" ");
                }
            }
        }.execute();
    }

    private SessionRecord selected() {
        int row = table.getSelectedRow();
        return row < 0 ? null : model.rows.get(table.convertRowIndexToModel(row));
    }

    private void updateButtons() {
        var r = selected();
        var now = Instant.now(context.clock());
        boolean open = r != null && r.isOpen(now);
        boolean own = r != null && r.userId().equals(user.id());
        end.setEnabled(open && (own || admin));
        end.setText(r != null && r.id().equals(context.sessions().currentId()) ? I18n.t("nav.logout") : I18n.t("sessions.end"));
        endOthers.setEnabled(context.sessions().history(user.id()).stream()
                .anyMatch(s -> s.isOpen(now) && !s.id().equals(context.sessions().currentId())));
        endAll.setEnabled(admin && r != null && !r.userId().isEmpty() && !r.userId().equals(user.id()));
    }

    private void endSelected() {
        var r = selected();
        if (r == null) {
            return;
        }
        if (r.id().equals(context.sessions().currentId())) {
            onLogout.run();
            return;
        }
        if (!Dialogs.confirm(this, I18n.t("sessions.end"), I18n.t("sessions.endConfirm",
                names.getOrDefault(r.userId(), r.email()), when(r.started())), I18n.t("sessions.end"), true)) {
            return;
        }
        try {
            context.sessions().revoke(r.id());
            toaster.show(Dialogs.Tone.SUCCESS, I18n.t("sessions.ended"), I18n.t("sessions.endedText"));
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
        }
        reload();
    }

    private void endOthers() {
        try {
            int count = context.sessions().revokeAll(user.id(), true, SessionRecord.EndReason.REVOKED);
            toaster.show(Dialogs.Tone.SUCCESS, I18n.t("sessions.ended"), I18n.t("sessions.endedCount", count));
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
        }
        reload();
    }

    private void endAllOfUser() {
        var r = selected();
        if (r == null || r.userId().isEmpty()) {
            return;
        }
        var name = names.getOrDefault(r.userId(), r.email());
        if (!Dialogs.confirm(this, I18n.t("sessions.endAllOfUser"), I18n.t("sessions.endAllConfirm", name),
                I18n.t("sessions.endAllOfUser"), true)) {
            return;
        }
        try {
            int count = context.sessions().revokeAll(r.userId(), false, SessionRecord.EndReason.REVOKED);
            toaster.show(Dialogs.Tone.SUCCESS, I18n.t("sessions.ended"), I18n.t("sessions.endedCount", count));
        } catch (IOException e) {
            toaster.show(Dialogs.Tone.ERROR, I18n.t("error.save.title"), Dialogs.error(e));
        }
        reload();
    }

    private static String when(Instant instant) {
        if (instant == null) {
            return "–";
        }
        return WHEN.format(instant.atZone(ZoneId.systemDefault()));
    }

    private final class Model extends AbstractTableModel {
        private final String[] columns;
        private List<SessionRecord> rows = List.of();
        private Instant now = Instant.now();
        private String current = "";

        Model() {
            columns = admin
                    ? new String[]{"sessions.col.status", "sessions.col.user", "sessions.col.start", "sessions.col.end",
                    "sessions.col.method", "sessions.col.device", "sessions.col.ip"}
                    : new String[]{"sessions.col.status", "sessions.col.start", "sessions.col.end",
                    "sessions.col.method", "sessions.col.device", "sessions.col.ip"};
        }

        void set(List<SessionRecord> next, Instant at, String currentId) {
            rows = List.copyOf(next);
            now = at;
            current = currentId;
            fireTableDataChanged();
        }

        String column(int index) {
            return columns[index];
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return I18n.t(columns[column]);
        }

        @Override
        public Object getValueAt(int row, int column) {
            return rows.get(row);
        }
    }

    private final class Renderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean focus,
                                                       int row, int column) {
            super.getTableCellRendererComponent(table, "", isSelected, false, row, column);
            var r = (SessionRecord) value;
            setBorder(new EmptyBorder(0, 12, 0, 12));
            setIcon(null);
            setFont(Theme.BODY);
            setForeground(Theme.TEXT);
            setHorizontalAlignment(SwingConstants.LEADING);
            setToolTipText(null);
            if (!isSelected) {
                setBackground(Theme.SURFACE);
            }
            var status = r.status(model.now, model.current);
            switch (model.column(column)) {
                case "sessions.col.status" -> {
                    setIcon(new Dot(color(status), 8));
                    setIconTextGap(8);
                    var text = I18n.t("sessions.status." + status.name());
                    if (status == SessionRecord.Status.ENDED || status == SessionRecord.Status.FAILED) {
                        text = text + " · " + I18n.t("sessions.reason." + r.reason().name());
                    }
                    setText(text);
                    setToolTipText(text);
                }
                case "sessions.col.user" -> {
                    var name = names.get(r.userId());
                    setText("<html><b>" + Text.html(name == null ? r.email() : name) + "</b><br><span style='color:"
                            + Theme.hex(Theme.TEXT_SECONDARY) + "'>" + Text.html(r.email()) + "</span></html>");
                }
                case "sessions.col.start" -> setText(when(r.started()));
                case "sessions.col.end" -> {
                    if (r.method() == SessionRecord.Method.FAILED) {
                        setText("–");
                    } else if (r.isOpen(model.now)) {
                        var expires = r.expires() == null ? "" : "<br><span style='color:" + Theme.hex(Theme.TEXT_SECONDARY) + "'>"
                                + Text.html(I18n.t("sessions.until", when(r.expires()))) + "</span>";
                        setText("<html>" + Text.html(I18n.t("sessions.lastSeen", when(r.lastSeen()))) + expires + "</html>");
                    } else {
                        setText("<html>" + Text.html(when(r.ended())) + "<br><span style='color:" + Theme.hex(Theme.TEXT_SECONDARY)
                                + "'>" + Text.html(Durations.format(r.length(model.now)) + " h") + "</span></html>");
                    }
                }
                case "sessions.col.method" -> setText(I18n.t("sessions.method." + r.method().name())
                        + (r.remembered() ? " · " + I18n.t("sessions.rememberedShort") : ""));
                case "sessions.col.device" -> {
                    setIcon(new Glyph(Glyph.Kind.DEVICE, 14, Theme.TEXT_SECONDARY));
                    setIconTextGap(8);
                    setText("<html>" + Text.html(r.host().isEmpty() ? "?" : r.host()) + "<br><span style='color:"
                            + Theme.hex(Theme.TEXT_SECONDARY) + "'>" + Text.html(r.os()) + "</span></html>");
                    if (r.deviceId().equals(context.sessions().deviceId())) {
                        setToolTipText(I18n.t("sessions.thisComputer"));
                    }
                }
                default -> {
                    var pub = r.publicIp().isEmpty() ? "" : r.publicIp();
                    var local = r.localIps();
                    setText("<html>" + Text.html(pub.isEmpty() ? (local.isEmpty() ? "–" : first(local)) : pub)
                            + "<br><span style='color:" + Theme.hex(Theme.TEXT_SECONDARY) + "'>"
                            + Text.html(pub.isEmpty() ? I18n.t("sessions.localNet") : first(local)) + "</span></html>");
                    setToolTipText((pub.isEmpty() ? "" : I18n.t("sessions.publicIp") + ": " + pub + "  ")
                            + (local.isEmpty() ? "" : I18n.t("sessions.localIp") + ": " + local));
                }
            }
            return this;
        }

        private static String first(String list) {
            int comma = list.indexOf(',');
            return comma < 0 ? list : list.substring(0, comma) + " …";
        }

        private static Color color(SessionRecord.Status status) {
            return switch (status) {
                case ACTIVE -> Theme.POSITIVE;
                case SUSPENDED -> Theme.ACCENT;
                case ENDED -> Theme.TEXT_DISABLED;
                case FAILED -> Theme.NEGATIVE;
            };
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
            return this;
        }
    }
}
