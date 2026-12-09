package dev.yooproject.ui;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.DayType;
import dev.yooproject.model.Durations;
import dev.yooproject.model.WorkDay;
import dev.yooproject.service.Timesheet;
import dev.yooproject.service.WorkTimeRules;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.time.Duration;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class MonthReport implements Printable {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.");
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final String[] HEADERS = {"print.date", "print.day", "print.type", "entry.start", "entry.end", "entry.pause",
            "summary.worked", "summary.target", "summary.balance", "print.remark"};
    private static final float[] WIDTHS = {0.075f, 0.045f, 0.155f, 0.07f, 0.07f, 0.065f, 0.07f, 0.07f, 0.085f, 0.295f};
    private static final boolean[] NUMERIC = {false, false, false, true, true, true, true, true, true, false};
    private static final Font TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 16);
    private static final Font META = new Font(Font.SANS_SERIF, Font.PLAIN, 9);
    private static final Font CELL = new Font(Font.SANS_SERIF, Font.PLAIN, 8);
    private static final Font CELL_BOLD = CELL.deriveFont(Font.BOLD);
    private static final Color RULE = new Color(0x9E9E9E);
    private static final Color SHADE = new Color(0xF1F1F1);
    private static final Color MUTED = new Color(0x5C5C5C);
    private static final BasicStroke THIN = new BasicStroke(0.5f);

    private final String month;
    private final String company;
    private final String status;
    private final String[] headers;
    private final String employee;
    private final String details;
    private final List<Row> rows;
    private final String[] totals;
    private final String footer;

    MonthReport(Timesheet sheet, YearMonth month, String employee, String company) {
        var contract = sheet.contract();
        this.month = I18n.monthYear(month);
        this.employee = employee;
        this.company = company;
        this.status = I18n.label(sheet.status(month));
        this.headers = java.util.Arrays.stream(HEADERS).map(I18n::t).toArray(String[]::new);
        this.details = contract.state().label() + " · " + I18n.t("print.weekly", Durations.format(contract.weeklyTarget()));

        var today = sheet.today();
        var list = new ArrayList<Row>(31);
        for (var date = month.atDay(1); !date.isAfter(month.atEndOfMonth()); date = date.plusDays(1)) {
            var day = sheet.day(date);
            var target = sheet.target(date);
            var worked = day.worked();
            boolean hasEntries = !day.entries().isEmpty();
            var kind = sheet.holidays().nameOf(date)
                    .orElse(day.type() != DayType.WORK || hasEntries ? I18n.label(day.type()) : "");
            list.add(new Row(new String[]{
                    DATE.format(date),
                    I18n.weekdayShort(date.getDayOfWeek()),
                    kind,
                    day.begin().map(TIME::format).orElse(""),
                    day.finish().map(TIME::format).orElse(""),
                    hasEntries ? Durations.format(Duration.ofMinutes(WorkTimeRules.breakMinutes(day))) : "",
                    hasEntries ? Durations.format(worked) : "",
                    target.isZero() ? "" : Durations.format(target),
                    hasEntries || (!target.isZero() && !date.isAfter(today))
                            ? Durations.signed(worked.minus(date.isAfter(today) ? Duration.ZERO : target)) : "",
                    remark(day)
            }, !sheet.isWorkingDay(date)));
        }
        this.rows = List.copyOf(list);

        var summary = sheet.summarize(month.atDay(1), month.atEndOfMonth());
        var cutoff = month.atEndOfMonth().isAfter(today) ? today : month.atEndOfMonth();
        var balance = sheet.summarize(month.atDay(1), cutoff).balance()
                .plus(sheet.summarize(cutoff.plusDays(1), month.atEndOfMonth()).worked());
        this.totals = new String[]{I18n.t("print.total"), "", "", "", "", "", Durations.format(summary.worked()),
                Durations.format(summary.target()), Durations.signed(balance), ""};
        this.footer = I18n.t("print.footer", summary.vacationDays(), summary.sickDays(), FULL_DATE.format(today),
                sheet.audit().isIntact() ? I18n.t("print.auditOk") : I18n.t("print.auditBroken"));
    }

    private static String remark(WorkDay day) {
        var projects = day.entries().stream()
                .map(entry -> entry.project().isEmpty() ? entry.activity() : entry.project())
                .filter(text -> !text.isEmpty())
                .distinct();
        var note = day.note().isEmpty() ? Stream.<String>empty() : Stream.of(day.note().replace('\n', ' '));
        return Stream.concat(projects, note).collect(Collectors.joining(" · "));
    }

    @Override
    public int print(Graphics graphics, PageFormat format, int page) {
        if (page > 0) {
            return NO_SUCH_PAGE;
        }
        var g = (Graphics2D) graphics.create();
        try {
            g.translate(format.getImageableX(), format.getImageableY());
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

            float width = (float) format.getImageableWidth();
            float height = (float) format.getImageableHeight();
            float top = drawHeader(g, width) + 12;
            float signatures = height - 34;
            float rowHeight = Math.min(16f, (signatures - 48 - top) / (rows.size() + 2));
            float bottom = drawTable(g, width, top, rowHeight);

            g.setFont(META);
            g.setColor(MUTED);
            g.drawString(footer, 0, bottom + 16);
            drawSignatures(g, width, height);
        } finally {
            g.dispose();
        }
        return PAGE_EXISTS;
    }

    private float drawHeader(Graphics2D g, float width) {
        g.setColor(Color.BLACK);
        g.setFont(TITLE);
        var fm = g.getFontMetrics();
        g.drawString(company.isEmpty() ? I18n.t("app.name") : I18n.t("app.name") + " · " + company, 0, fm.getAscent());
        g.drawString(month, width - fm.stringWidth(month), fm.getAscent());
        float y = fm.getHeight() + 6;

        g.setFont(META);
        fm = g.getFontMetrics();
        g.drawString(I18n.t("print.employee", employee) + "   ·   " + status, 0, y + fm.getAscent());
        g.setColor(MUTED);
        g.drawString(details, width - fm.stringWidth(details), y + fm.getAscent());
        y += fm.getHeight() + 6;

        g.setColor(RULE);
        g.setStroke(THIN);
        g.draw(new Line2D.Float(0, y, width, y));
        return y;
    }

    private float drawTable(Graphics2D g, float width, float top, float rowHeight) {
        var columns = new float[WIDTHS.length + 1];
        for (int i = 0; i < WIDTHS.length; i++) {
            columns[i + 1] = columns[i] + WIDTHS[i] * width;
        }
        columns[WIDTHS.length] = width;

        float y = top;
        drawRow(g, headers, columns, y, rowHeight, CELL_BOLD, null);
        y += rowHeight;
        g.setColor(Color.BLACK);
        g.draw(new Line2D.Float(0, y, width, y));

        for (var row : rows) {
            drawRow(g, row.cells(), columns, y, rowHeight, CELL, row.shaded() ? SHADE : null);
            y += rowHeight;
        }
        g.setColor(Color.BLACK);
        g.draw(new Line2D.Float(0, y, width, y));
        drawRow(g, totals, columns, y, rowHeight, CELL_BOLD, null);
        return y + rowHeight;
    }

    private static void drawRow(Graphics2D g, String[] cells, float[] columns, float y, float height, Font font, Color fill) {
        if (fill != null) {
            g.setColor(fill);
            g.fill(new Rectangle2D.Float(0, y, columns[columns.length - 1], height));
        }
        g.setFont(font);
        g.setColor(Color.BLACK);
        var fm = g.getFontMetrics();
        float baseline = y + (height - fm.getHeight()) / 2 + fm.getAscent();
        for (int i = 0; i < cells.length; i++) {
            float left = columns[i] + 3;
            float right = columns[i + 1] - 3;
            var text = Theme.fit(cells[i], fm, right - left);
            g.drawString(text, NUMERIC[i] ? right - fm.stringWidth(text) : left, baseline);
        }
    }

    private static void drawSignatures(Graphics2D g, float width, float height) {
        float line = height - 14;
        float length = width * 0.38f;
        g.setColor(Color.BLACK);
        g.setStroke(THIN);
        g.draw(new Line2D.Float(0, line, length, line));
        g.draw(new Line2D.Float(width - length, line, width, line));
        g.setFont(META);
        g.setColor(MUTED);
        float baseline = line + g.getFontMetrics().getAscent() + 2;
        g.drawString(I18n.t("print.signEmployee"), 0, baseline);
        g.drawString(I18n.t("print.signManager"), width - length, baseline);
    }

    private record Row(String[] cells, boolean shaded) {
    }
}
