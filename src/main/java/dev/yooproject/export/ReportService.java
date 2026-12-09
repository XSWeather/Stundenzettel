package dev.yooproject.export;

import dev.yooproject.i18n.I18n;
import dev.yooproject.model.AuditAction;
import dev.yooproject.model.Durations;
import dev.yooproject.model.EntrySource;
import dev.yooproject.model.OrgSettings;
import dev.yooproject.model.User;
import dev.yooproject.security.Crypto;
import dev.yooproject.service.Json;
import dev.yooproject.service.Timesheet;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ReportService {

    public static final String FORMAT = "stundenzettel-report/1";
    public static final String GENERATOR = "Stundenzettel 2.0";
    private static final Set<AuditAction> CORRECTIONS =
            EnumSet.of(AuditAction.ENTRY_ADDED, AuditAction.ENTRY_CHANGED, AuditAction.ENTRY_REMOVED, AuditAction.TYPE_CHANGED);

    public record Report(String fileName, String json, String csv, String subject, String body) {
    }

    public record Verification(boolean valid, String reason, Map<String, Object> payload) {
    }

    private final Clock clock;

    public ReportService(Clock clock) {
        this.clock = clock;
    }

    public Report build(User user, Timesheet sheet, YearMonth month, OrgSettings org) {
        var payload = payload(user, sheet, month, org);
        var signature = Crypto.hmac(org.delivery().signingSecret(), Json.write(payload, false));
        var document = new LinkedHashMap<String, Object>();
        document.put("payload", payload);
        document.put("signature", Map.of("algorithm", "HMAC-SHA256", "value", signature));

        var totals = sheet.summarize(month.atDay(1), month.atEndOfMonth());
        var base = "Stundenzettel_" + month + "_" + user.email().replaceAll("[^A-Za-z0-9._-]", "_");
        var subject = I18n.t("report.subject", user.displayName(), I18n.monthYear(month));
        var body = I18n.t("report.body", user.displayName(), I18n.monthYear(month),
                Durations.format(totals.target()), Durations.format(totals.worked()), Durations.signed(totals.balance()),
                totals.vacationDays(), totals.sickDays(), signature.substring(0, 16));
        return new Report(base, Json.write(document, true), new CsvExporter(sheet).render(month), subject, body);
    }

    private Map<String, Object> payload(User user, Timesheet sheet, YearMonth month, OrgSettings org) {
        var contract = sheet.contract();
        var days = new ArrayList<Map<String, Object>>();
        long manual = 0;
        long clocked = 0;
        for (var date = month.atDay(1); !date.isAfter(month.atEndOfMonth()); date = date.plusDays(1)) {
            var day = sheet.day(date);
            var entries = new ArrayList<Map<String, Object>>();
            for (var e : day.entries()) {
                var entry = new LinkedHashMap<String, Object>();
                entry.put("start", e.start().toString());
                entry.put("end", e.end().toString());
                entry.put("pauseMinutes", e.pause().toMinutes());
                entry.put("netMinutes", e.net().toMinutes());
                entry.put("project", e.project());
                entry.put("activity", e.activity());
                entry.put("source", e.source().name());
                entries.add(entry);
                if (e.source() == EntrySource.CLOCK) {
                    clocked++;
                } else {
                    manual++;
                }
            }
            var target = sheet.target(date);
            if (entries.isEmpty() && target.isZero() && day.isBlank() && sheet.holidays().nameOf(date).isEmpty()) {
                continue;
            }
            var item = new LinkedHashMap<String, Object>();
            item.put("date", date.toString());
            item.put("type", day.type().name());
            item.put("holiday", sheet.holidays().nameOf(date).orElse(""));
            item.put("targetMinutes", target.toMinutes());
            item.put("workedMinutes", day.worked().toMinutes());
            item.put("note", day.note());
            item.put("entries", entries);
            days.add(item);
        }

        var zone = ZoneId.systemDefault();
        long late = sheet.auditEvents().stream()
                .filter(a -> CORRECTIONS.contains(a.action()) && a.date() != null && YearMonth.from(a.date()).equals(month))
                .filter(a -> a.at().atZone(zone).toLocalDate().isAfter(a.date().plusDays(1)))
                .count();
        long events = sheet.auditEvents().stream()
                .filter(a -> a.date() != null && YearMonth.from(a.date()).equals(month))
                .count();

        var totals = sheet.summarize(month.atDay(1), month.atEndOfMonth());
        var result = new LinkedHashMap<String, Object>();
        result.put("format", FORMAT);
        result.put("generator", GENERATOR);
        result.put("generatedAt", Instant.now(clock).toString());
        result.put("company", org.company());
        result.put("month", month.toString());
        result.put("status", sheet.status(month).name());
        result.put("employee", Map.of("id", user.id(), "name", user.displayName(), "email", user.email()));
        result.put("contract", Map.of(
                "weeklyMinutes", contract.weeklyTarget().toMinutes(),
                "dailyMinutes", contract.dailyTarget().toMinutes(),
                "vacationDays", (long) contract.vacationDays(),
                "state", contract.state().name()));
        result.put("totals", Map.of(
                "targetMinutes", totals.target().toMinutes(),
                "workedMinutes", totals.worked().toMinutes(),
                "balanceMinutes", totals.balance().toMinutes(),
                "vacationDays", (long) totals.vacationDays(),
                "sickDays", (long) totals.sickDays()));
        result.put("integrity", Map.of(
                "clockEntries", clocked,
                "manualEntries", manual,
                "lateCorrections", late,
                "auditEvents", events,
                "auditChainValid", sheet.audit().isIntact(),
                "auditHead", sheet.audit().head()));
        result.put("days", days);
        return result;
    }

    @SuppressWarnings("unchecked")
    public static Verification verify(String json, String secret) {
        try {
            if (!(Json.parse(json) instanceof Map<?, ?> document)
                    || !(document.get("payload") instanceof Map<?, ?> payload)
                    || !(document.get("signature") instanceof Map<?, ?> signature)) {
                return new Verification(false, "verify.malformed", Map.of());
            }
            var typed = (Map<String, Object>) payload;
            if (!FORMAT.equals(typed.get("format"))) {
                return new Verification(false, "verify.format", typed);
            }
            var expected = Crypto.hmac(secret, Json.write(typed, false));
            boolean valid = Crypto.sameHex(expected, String.valueOf(signature.get("value")));
            return new Verification(valid, valid ? "verify.ok" : "verify.signature", typed);
        } catch (IllegalArgumentException e) {
            return new Verification(false, "verify.malformed", Map.of());
        }
    }

    public static List<String> summaryLines(Map<String, Object> payload) {
        var lines = new ArrayList<String>();
        if (payload.get("employee") instanceof Map<?, ?> employee) {
            lines.add(employee.get("name") + " <" + employee.get("email") + ">");
        }
        lines.add(String.valueOf(payload.getOrDefault("month", "")));
        if (payload.get("totals") instanceof Map<?, ?> totals) {
            lines.add(I18n.t("summary.worked") + ": " + minutes(totals.get("workedMinutes"))
                    + " · " + I18n.t("summary.balance") + ": " + minutes(totals.get("balanceMinutes")));
        }
        if (payload.get("integrity") instanceof Map<?, ?> integrity) {
            lines.add(I18n.t("verify.integrity", integrity.get("clockEntries"), integrity.get("manualEntries"),
                    integrity.get("lateCorrections"), Boolean.TRUE.equals(integrity.get("auditChainValid"))
                            ? I18n.t("common.yes") : I18n.t("common.no")));
        }
        return lines;
    }

    private static String minutes(Object value) {
        return value instanceof Number n ? Durations.signed(Duration.ofMinutes(n.longValue())) : "–";
    }
}
