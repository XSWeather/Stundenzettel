package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.AuditEvent;
import dev.yooproject.model.User;
import dev.yooproject.service.AuditLog;
import dev.yooproject.service.Timesheet;
import dev.yooproject.storage.StorageException;

import javax.swing.Box;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

final class AuditPage extends Page {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

    private record Choice(User user) {

        @Override
        public String toString() {
            return user.name().isEmpty() ? user.email() : user.name() + " · " + user.email();
        }
    }

    private final AppContext context;
    private final User viewer;
    private final Timesheet ownSheet;
    private final Model model = new Model();
    private final JLabel subtitle = new JLabel();
    private final JLabel integrity = new JLabel();
    private final HintField search = new HintField(I18n.t("audit.search"), 22);
    private final JComboBox<Choice> person = new JComboBox<>();
    private final Runnable listener = this::reload;
    private User shownUser;
    private AuditLog shown;
    private String loadError;

    AuditPage(AppContext context, User viewer, Timesheet ownSheet) {
        super(new BorderLayout(0, 16));
        this.context = context;
        this.viewer = viewer;
        this.ownSheet = ownSheet;

        var title = new JLabel(I18n.t("audit.title"));
        title.setFont(Theme.TITLE);
        subtitle.setFont(Theme.BODY);
        subtitle.setForeground(Theme.TEXT_SECONDARY);
        var titles = Theme.panel(new BorderLayout(0, 4));
        titles.add(title, BorderLayout.NORTH);
        titles.add(subtitle, BorderLayout.SOUTH);
        var header = Theme.panel(new BorderLayout(16, 0));
        header.add(titles, BorderLayout.WEST);
        search.setPreferredSize(new Dimension(260, 34));
        var controls = Box.createHorizontalBox();
        if (viewer.isAdmin()) {
            person.addItem(new Choice(viewer));
            for (var user : context.auth().users()) {
                if (!user.id().equals(viewer.id())) {
                    person.addItem(new Choice(user));
                }
            }
            person.setPreferredSize(new Dimension(260, 34));
            controls.add(person);
            controls.add(Box.createHorizontalStrut(10));
        }
        controls.add(search);
        var controlsHolder = Theme.panel(new GridBagLayout());
        controlsHolder.add(controls);
        header.add(controlsHolder, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        var table = new JTable(model);
        table.setRowHeight(32);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(Object.class, new Renderer());
        table.getTableHeader().setReorderingAllowed(false);
        int[] widths = {150, 200, 170, 100, 420};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        var card = new Card(new BorderLayout(0, 12));
        integrity.setFont(Theme.BODY_STRONG);
        integrity.setIconTextGap(8);
        card.add(integrity, BorderLayout.NORTH);
        var scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.STROKE));
        card.add(scroll, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);

        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                reload();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                reload();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                reload();
            }
        });
        person.addActionListener(e -> select());
        load(viewer);
        ownSheet.addListener(listener);
    }

    @Override
    void activated() {
        load(shownUser);
        render();
    }

    @Override
    void dispose() {
        ownSheet.removeListener(listener);
    }

    private void reload() {
        if (isShowing()) {
            render();
        }
    }

    private void select() {
        if (person.getSelectedItem() instanceof Choice choice && !choice.user().id().equals(shownUser.id())) {
            load(choice.user());
            render();
        }
    }

    private void load(User user) {
        shownUser = user;
        subtitle.setText(I18n.t("audit.subtitle", user.displayName()));
        if (user.id().equals(viewer.id())) {
            shown = ownSheet.audit();
            loadError = null;
            return;
        }
        try {
            shown = new AuditLog(context.repository().loadAccount(user.id()).audit());
            loadError = null;
        } catch (StorageException e) {
            shown = null;
            loadError = Dialogs.error(e);
        }
    }

    private void render() {
        if (shown == null) {
            integrity.setIcon(new Glyph(Glyph.Kind.WARNING, 18, Theme.NEGATIVE));
            integrity.setForeground(Theme.NEGATIVE);
            integrity.setText(loadError);
            model.set(List.of());
            return;
        }
        var audit = shown;
        int broken = audit.firstBroken();
        var events = audit.events();
        if (broken < 0) {
            integrity.setIcon(new Glyph(Glyph.Kind.SHIELD, 18, Theme.POSITIVE));
            integrity.setForeground(Theme.POSITIVE);
            integrity.setText(I18n.t("audit.intact", events.size(), audit.head().substring(0, 12)));
        } else {
            integrity.setIcon(new Glyph(Glyph.Kind.WARNING, 18, Theme.NEGATIVE));
            integrity.setForeground(Theme.NEGATIVE);
            integrity.setText(I18n.t("audit.broken", broken + 1));
        }
        var filter = search.getText().strip().toLowerCase(Locale.ROOT);
        var list = events.reversed().stream()
                .filter(e -> filter.isEmpty() || line(e).toLowerCase(Locale.ROOT).contains(filter))
                .toList();
        model.set(list);
    }

    private static String line(AuditEvent e) {
        return e.actor() + ' ' + I18n.label(e.action()) + ' ' + (e.date() == null ? "" : e.date()) + ' ' + e.detail();
    }

    private static final class Model extends AbstractTableModel {
        private static final String[] COLUMNS = {"audit.col.time", "audit.col.user", "audit.col.action", "audit.col.date", "audit.col.detail"};
        private List<AuditEvent> rows = List.of();

        void set(List<AuditEvent> next) {
            rows = next;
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
            var e = rows.get(row);
            return switch (column) {
                case 0 -> STAMP.format(e.at().atZone(ZoneId.systemDefault()));
                case 1 -> e.actor();
                case 2 -> I18n.label(e.action());
                case 3 -> e.date() == null ? "" : I18n.shortDate(e.date());
                default -> e.detail();
            };
        }
    }

    private static final class Renderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, false, row, column);
            setBorder(new EmptyBorder(0, 10, 0, 10));
            setFont(column == 2 ? Theme.BODY_STRONG : Theme.BODY);
            setForeground(column == 4 || column == 1 ? Theme.TEXT_SECONDARY : Theme.TEXT);
            if (!selected) {
                setBackground(row % 2 == 0 ? Theme.SURFACE : Theme.SURFACE_ALT);
            }
            setToolTipText(column == 4 && value != null && !value.toString().isEmpty() ? value.toString() : null);
            return this;
        }
    }
}
