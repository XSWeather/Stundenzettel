package dev.yooproject.export;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.DayType;
import dev.yooproject.model.Durations;
import dev.yooproject.service.Timesheet;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

public final class CsvExporter {

    private static final String LINE_END = "\r\n";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern NUMERIC = Pattern.compile("[+\\-\u2212]?\\d+([:,.]\\d+)?");

    private final Timesheet sheet;

    public CsvExporter(Timesheet sheet) {
        this.sheet = sheet;
    }

    public void export(YearMonth month, Path file) throws IOException {
        Files.writeString(file, '﻿' + render(month), StandardCharsets.UTF_8);
    }

    public String render(YearMonth month) {
        var out = new StringBuilder(8192);
        row(out, I18n.t("csv.date"), I18n.t("csv.weekday"), I18n.t("csv.type"), I18n.t("csv.start"), I18n.t("csv.end"),
                I18n.t("csv.pause"), I18n.t("csv.worked"), I18n.t("csv.hours"), I18n.t("csv.project"),
                I18n.t("csv.activity"), I18n.t("csv.source"), I18n.t("csv.note"));

        for (var date = month.atDay(1); !date.isAfter(month.atEndOfMonth()); date = date.plusDays(1)) {
            var day = sheet.day(date);
            var holiday = sheet.holidays().nameOf(date);
            var kind = holiday.orElse(I18n.label(day.type()));
            var weekday = I18n.weekdayLong(date.getDayOfWeek());
            if (day.entries().isEmpty()) {
                if (holiday.isPresent() || day.type() != DayType.WORK || !day.note().isEmpty()) {
                    row(out, DATE.format(date), weekday, kind, "", "", "", "", "", "", "", "", day.note());
                }
                continue;
            }
            boolean first = true;
            for (var entry : day.entries()) {
                row(out, DATE.format(date), weekday, kind, TIME.format(entry.start()), TIME.format(entry.end()),
                        Durations.format(entry.pause()), Durations.format(entry.net()), Durations.decimal(entry.net()),
                        entry.project(), entry.activity(), I18n.label(entry.source()), first ? day.note() : "");
                first = false;
            }
        }

        var summary = sheet.summarize(month.atDay(1), month.atEndOfMonth());
        out.append(LINE_END);
        row(out, I18n.t("summary.target"), "", "", "", "", "", Durations.format(summary.target()), Durations.decimal(summary.target()));
        row(out, I18n.t("summary.worked"), "", "", "", "", "", Durations.format(summary.worked()), Durations.decimal(summary.worked()));
        row(out, I18n.t("summary.balance"), "", "", "", "", "", "", Durations.decimal(summary.balance()));
        row(out, I18n.t("summary.vacationDays"), Integer.toString(summary.vacationDays()));
        row(out, I18n.t("summary.sickDays"), Integer.toString(summary.sickDays()));
        return out.toString();
    }

    private static void row(StringBuilder out, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                out.append(';');
            }
            out.append(escape(cells[i]));
        }
        out.append(LINE_END);
    }

    private static String escape(String value) {
        if (value.isEmpty()) {
            return value;
        }
        var text = "=+-@".indexOf(value.charAt(0)) >= 0 && !NUMERIC.matcher(value).matches() ? "'" + value : value;
        boolean quote = text.chars().anyMatch(c -> c == ';' || c == '"' || c == '\n' || c == '\r');
        return quote ? '"' + text.replace("\"", "\"\"") + '"' : text;
    }
}
