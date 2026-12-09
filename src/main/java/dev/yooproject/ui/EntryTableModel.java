package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.Durations;
import dev.yooproject.model.TimeEntry;

import javax.swing.table.AbstractTableModel;
import java.time.format.DateTimeFormatter;
import java.util.List;

final class EntryTableModel extends AbstractTableModel {

    static final int SOURCE = 0;
    private static final String[] COLUMNS = {"", "entry.start", "entry.end", "entry.pause", "entry.duration", "entry.project", "entry.activity"};
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private List<TimeEntry> entries = List.of();

    void setEntries(List<TimeEntry> next) {
        if (!next.equals(entries)) {
            entries = next;
            fireTableDataChanged();
        }
    }

    TimeEntry get(int row) {
        return entries.get(row);
    }

    @Override
    public int getRowCount() {
        return entries.size();
    }

    @Override
    public int getColumnCount() {
        return COLUMNS.length;
    }

    @Override
    public String getColumnName(int column) {
        return COLUMNS[column].isEmpty() ? "" : I18n.t(COLUMNS[column]);
    }

    @Override
    public Object getValueAt(int row, int column) {
        var entry = entries.get(row);
        return switch (column) {
            case SOURCE -> entry.source();
            case 1 -> TIME.format(entry.start());
            case 2 -> TIME.format(entry.end()) + (entry.overnight() ? " +1" : "");
            case 3 -> entry.pause().isZero() ? "–" : Durations.format(entry.pause());
            case 4 -> Durations.format(entry.net());
            case 5 -> entry.project();
            default -> entry.activity();
        };
    }
}
