package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.EntrySource;

import javax.swing.BorderFactory;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;

final class EntryTable extends JTable {

    private static final int[] WIDTHS = {30, 62, 66, 58, 60, 110, 120};
    private static final int FIXED_COLUMNS = 5;

    EntryTable(EntryTableModel model) {
        super(model);
        setRowHeight(34);
        setShowGrid(false);
        setIntercellSpacing(new Dimension(0, 0));
        setFillsViewportHeight(true);
        setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        setBackground(Theme.SURFACE);
        setForeground(Theme.TEXT);
        setSelectionBackground(Theme.ACCENT_SOFT);
        setSelectionForeground(Theme.TEXT);
        setDefaultRenderer(Object.class, new CellRenderer());

        var header = getTableHeader();
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new HeaderRenderer());
        var columns = getColumnModel();
        for (int i = 0; i < WIDTHS.length; i++) {
            var column = columns.getColumn(i);
            column.setPreferredWidth(WIDTHS[i]);
            if (i < FIXED_COLUMNS) {
                column.setMinWidth(WIDTHS[i]);
                column.setMaxWidth(WIDTHS[i] + (i == 0 ? 0 : 16));
            }
        }
    }

    private static boolean numeric(int column) {
        return column >= 3 && column <= 4;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (getRowCount() > 0) {
            return;
        }
        var g = Theme.smooth(graphics);
        try {
            var visible = getVisibleRect();
            int middle = visible.y + visible.height / 2;
            new Glyph(Glyph.Kind.CLOCK, 26, Theme.STROKE_STRONG).paintIcon(this, g, (getWidth() - 26) / 2, middle - 46);
            var title = I18n.t("day.empty");
            var hint = I18n.t("day.emptyHint");
            g.setFont(Theme.BODY_STRONG);
            var fm = g.getFontMetrics();
            g.setColor(Theme.TEXT_SECONDARY);
            g.drawString(title, (getWidth() - fm.stringWidth(title)) / 2, middle);
            g.setFont(Theme.CAPTION);
            fm = g.getFontMetrics();
            g.setColor(Theme.TEXT_DISABLED);
            g.drawString(hint, (getWidth() - fm.stringWidth(hint)) / 2, middle + fm.getHeight() + 2);
        } finally {
            g.dispose();
        }
    }

    private static final class CellRenderer extends DefaultTableCellRenderer {

        private final Border padding = new EmptyBorder(0, 9, 0, 9);

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            boolean source = column == EntryTableModel.SOURCE;
            super.getTableCellRendererComponent(table, source ? "" : value, selected, false, row, column);
            setBorder(padding);
            setIcon(null);
            setToolTipText(null);
            if (source && value instanceof EntrySource s) {
                boolean clock = s == EntrySource.CLOCK;
                setIcon(new Glyph(clock ? Glyph.Kind.CLOCK : Glyph.Kind.PENCIL, 14, clock ? Theme.POSITIVE : Theme.TEXT_SECONDARY));
                setToolTipText(I18n.t("source." + s.name()));
                setHorizontalAlignment(SwingConstants.CENTER);
            } else {
                setHorizontalAlignment(numeric(column) ? SwingConstants.TRAILING : SwingConstants.LEADING);
            }
            setFont(column == 4 ? Theme.BODY_STRONG : Theme.BODY);
            setForeground(column >= 5 && !selected ? Theme.TEXT_SECONDARY : Theme.TEXT);
            if (!selected) {
                setBackground(Theme.SURFACE);
            }
            return this;
        }
    }

    private static final class HeaderRenderer extends DefaultTableCellRenderer {

        HeaderRenderer() {
            setOpaque(true);
            setFont(Theme.CAPTION_STRONG);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.STROKE),
                    new EmptyBorder(9, 9, 9, 9)));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            setText(value == null ? "" : value.toString());
            setHorizontalAlignment(numeric(column) ? SwingConstants.TRAILING : SwingConstants.LEADING);
            setBackground(Theme.SURFACE);
            setForeground(Theme.TEXT_SECONDARY);
            return this;
        }
    }
}
