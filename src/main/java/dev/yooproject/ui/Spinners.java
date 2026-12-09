package dev.yooproject.ui;

import javax.swing.JSpinner;
import javax.swing.SpinnerDateModel;
import javax.swing.text.DefaultFormatter;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Date;

final class Spinners {

    private static final LocalDate ANCHOR = LocalDate.of(2000, 1, 3);

    private Spinners() {
    }

    static JSpinner time(LocalTime value) {
        var spinner = new JSpinner(new SpinnerDateModel(toDate(value), null, null, Calendar.MINUTE));
        spinner.setEditor(new JSpinner.DateEditor(spinner, "HH:mm"));
        liveCommit(spinner, 4);
        return spinner;
    }

    static LocalTime time(JSpinner spinner) {
        return LocalTime.ofInstant(((Date) spinner.getValue()).toInstant(), ZoneId.systemDefault())
                .truncatedTo(ChronoUnit.MINUTES);
    }

    static JSpinner liveCommit(JSpinner spinner, int columns) {
        if (spinner.getEditor() instanceof JSpinner.DefaultEditor editor) {
            var field = editor.getTextField();
            field.setColumns(columns);
            if (field.getFormatter() instanceof DefaultFormatter formatter) {
                formatter.setCommitsOnValidEdit(true);
            }
        }
        return spinner;
    }

    private static Date toDate(LocalTime time) {
        return Date.from(time.atDate(ANCHOR).atZone(ZoneId.systemDefault()).toInstant());
    }
}
