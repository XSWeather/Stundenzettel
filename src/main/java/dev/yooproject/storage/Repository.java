package dev.yooproject.storage;

import dev.yooproject.model.AuditAction;
import dev.yooproject.model.AuditEvent;
import dev.yooproject.model.ClockState;
import dev.yooproject.model.Contract;
import dev.yooproject.model.DayType;
import dev.yooproject.model.DeliverySettings;
import dev.yooproject.model.EntrySource;
import dev.yooproject.model.FederalState;
import dev.yooproject.model.MonthStatus;
import dev.yooproject.model.OrgSettings;
import dev.yooproject.model.Preferences;
import dev.yooproject.model.Role;
import dev.yooproject.model.SecuritySettings;
import dev.yooproject.model.TimeEntry;
import dev.yooproject.model.User;
import dev.yooproject.model.WorkDay;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class Repository {

    private static final String USERS = "users.dat";
    private static final String ORG = "org.dat";
    private static final Pattern SAFE_ID = Pattern.compile("[0-9a-f-]{36}");

    private final Vault vault;

    public Vault vault() {
        return vault;
    }

    public Repository(Vault vault) {
        this.vault = vault;
    }

    public List<User> loadUsers() throws StorageException {
        var content = vault.read(USERS);
        if (content.isEmpty()) {
            return List.of();
        }
        var users = new ArrayList<User>();
        parse(USERS, content.get(), fields -> {
            if ("U".equals(fields.getFirst())) {
                users.add(new User(fields.get(1), fields.get(2), fields.get(3), Role.valueOf(fields.get(4)), fields.get(5),
                        Boolean.parseBoolean(fields.get(6)), Integer.parseInt(fields.get(7)), instant(fields.get(8)),
                        Instant.ofEpochMilli(Long.parseLong(fields.get(9))),
                        fields.size() > 10 && Boolean.parseBoolean(fields.get(10)),
                        fields.size() > 11 ? instant(fields.get(11)) : null));
            }
        });
        return users;
    }

    public void saveUsers(Collection<User> users) throws IOException {
        var out = new StringBuilder(users.size() * 160);
        for (var u : users) {
            line(out, "U", u.id(), u.email(), u.name(), u.role().name(), u.passwordHash(), Boolean.toString(u.active()),
                    Integer.toString(u.failedLogins()), u.lockedUntil() == null ? "" : Long.toString(u.lockedUntil().toEpochMilli()),
                    Long.toString(u.createdAt().toEpochMilli()), Boolean.toString(u.mustChangePassword()),
                    u.lastLogin() == null ? "" : Long.toString(u.lastLogin().toEpochMilli()));
        }
        vault.write(USERS, out.toString());
    }

    public Optional<OrgSettings> loadOrg() throws StorageException {
        var content = vault.read(ORG);
        if (content.isEmpty()) {
            return Optional.empty();
        }
        var org = new String[6][];
        parse(ORG, content.get(), fields -> {
            if ("O".equals(fields.getFirst())) {
                org[0] = fields.toArray(String[]::new);
            } else if ("X".equals(fields.getFirst())) {
                org[1] = fields.toArray(String[]::new);
            } else if ("Y".equals(fields.getFirst())) {
                org[2] = fields.toArray(String[]::new);
            }
        });
        if (org[0] == null || org[1] == null) {
            throw new StorageException("error.storage.corrupt", ORG, null);
        }
        var x = org[1];
        if (x.length < 12 || org[0].length < 6) {
            throw new StorageException("error.storage.corrupt", ORG, null);
        }
        var delivery = new DeliverySettings(DeliverySettings.Mode.valueOf(x[1]), x[2], Integer.parseInt(x[3]),
                DeliverySettings.Security.valueOf(x[4]), x[5], x[6], x[7], x[8], x[9], x[10], x[11]);
        var security = SecuritySettings.defaults();
        var y = org[2];
        if (y != null) {
            try {
                security = new SecuritySettings(Boolean.parseBoolean(y[1]), Integer.parseInt(y[2]),
                        Boolean.parseBoolean(y[3]), Boolean.parseBoolean(y[4]), Boolean.parseBoolean(y[5]), y[6], y[7],
                        Integer.parseInt(y[8]),
                        y.length > 9 ? Integer.parseInt(y[9]) : SecuritySettings.DEFAULT_AUTO_LOCK);
            } catch (RuntimeException e) {
                throw new StorageException("error.storage.corrupt", ORG, e);
            }
        }
        var o = org[0];
        return Optional.of(new OrgSettings(o[1], Integer.parseInt(o[2]), Boolean.parseBoolean(o[3]),
                Boolean.parseBoolean(o[4]), Duration.ofMinutes(Long.parseLong(o[5])), delivery, security));
    }

    public void saveOrg(OrgSettings org) throws IOException {
        var out = new StringBuilder(512);
        line(out, "O", org.company(), Integer.toString(org.idleMinutes()), Boolean.toString(org.autoBreak()),
                Boolean.toString(org.autoStop()), Long.toString(org.dailyLimit().toMinutes()));
        var d = org.delivery();
        line(out, "X", d.mode().name(), d.smtpHost(), Integer.toString(d.smtpPort()), d.security().name(), d.smtpUser(),
                d.smtpPassword(), d.sender(), d.recipients(), d.webhookUrl(), d.apiKey(), d.signingSecret());
        var s = org.security();
        line(out, "Y", Boolean.toString(s.selfRegistration()), Integer.toString(s.rememberDays()),
                Boolean.toString(s.bindToIp()), Boolean.toString(s.publicIpLookup()), Boolean.toString(s.captchaEnabled()),
                s.captchaSiteKey(), s.captchaSecret(), Integer.toString(s.historyDays()),
                Integer.toString(s.autoLockMinutes()));
        vault.write(ORG, out.toString());
    }

    public AccountData loadAccount(String userId) throws StorageException {
        var name = accountFile(userId);
        var content = vault.read(name);
        if (content.isEmpty()) {
            return AccountData.fresh();
        }
        var state = new Object() {
            Contract contract = Contract.standard();
            Preferences preferences = Preferences.defaults();
            ClockState clock;
            LocalDate date;
            DayType type;
            String note;
            List<TimeEntry> entries = new ArrayList<>();
        };
        var days = new ArrayList<WorkDay>(512);
        var months = new HashMap<YearMonth, MonthStatus>();
        var audit = new ArrayList<AuditEvent>(1024);

        parse(name, content.get(), f -> {
            switch (f.getFirst()) {
                case "C" -> state.contract = new Contract(Duration.ofMinutes(Long.parseLong(f.get(1))), days(f.get(2)),
                        Integer.parseInt(f.get(3)), FederalState.valueOf(f.get(4)));
                case "P" -> state.preferences = new Preferences(Boolean.parseBoolean(f.get(1)), Boolean.parseBoolean(f.get(2)));
                case "D" -> {
                    if (state.date != null) {
                        days.add(new WorkDay(state.date, state.type, state.entries, state.note));
                    }
                    state.date = LocalDate.parse(f.get(1));
                    state.type = DayType.valueOf(f.get(2));
                    state.note = f.get(3);
                    state.entries = new ArrayList<>(4);
                }
                case "E" -> {
                    if (state.date == null) {
                        throw new IllegalStateException("entry without day");
                    }
                    state.entries.add(new TimeEntry(LocalTime.parse(f.get(1)), LocalTime.parse(f.get(2)),
                            Duration.ofMinutes(Long.parseLong(f.get(3))), f.get(4), f.get(5), EntrySource.valueOf(f.get(6))));
                }
                case "M" -> months.put(YearMonth.parse(f.get(1)), MonthStatus.valueOf(f.get(2)));
                case "A" -> audit.add(new AuditEvent(Instant.ofEpochMilli(Long.parseLong(f.get(1))), f.get(2),
                        AuditAction.valueOf(f.get(3)), f.get(4).isEmpty() ? null : LocalDate.parse(f.get(4)), f.get(5), f.get(6)));
                case "S" -> state.clock = new ClockState(LocalDateTime.parse(f.get(1)),
                        f.get(2).isEmpty() ? null : LocalDateTime.parse(f.get(2)), Duration.ofSeconds(Long.parseLong(f.get(3))),
                        f.get(4), f.get(5), Boolean.parseBoolean(f.get(6)));
                default -> throw new IllegalStateException("unknown record " + f.getFirst());
            }
        });
        if (state.date != null) {
            days.add(new WorkDay(state.date, state.type, state.entries, state.note));
        }
        return new AccountData(state.contract, state.preferences, days, months, audit, state.clock);
    }

    public void saveAccount(String userId, AccountData data) throws IOException {
        var out = new StringBuilder(64 * 1024);
        var c = data.contract();
        line(out, "C", Long.toString(c.weeklyTarget().toMinutes()),
                c.workDays().stream().map(d -> Integer.toString(d.getValue())).collect(Collectors.joining(",")),
                Integer.toString(c.vacationDays()), c.state().name());
        var p = data.preferences();
        line(out, "P", Boolean.toString(p.overtimeWarnings()), Boolean.toString(p.notifications()));
        for (var day : data.days()) {
            line(out, "D", day.date().toString(), day.type().name(), day.note());
            for (var e : day.entries()) {
                line(out, "E", e.start().toString(), e.end().toString(), Long.toString(e.pause().toMinutes()),
                        e.project(), e.activity(), e.source().name());
            }
        }
        data.months().forEach((month, status) -> line(out, "M", month.toString(), status.name()));
        for (var a : data.audit()) {
            line(out, "A", Long.toString(a.at().toEpochMilli()), a.actor(), a.action().name(),
                    a.date() == null ? "" : a.date().toString(), a.detail(), a.hash());
        }
        var clock = data.clock();
        if (clock != null) {
            line(out, "S", clock.start().toString(), clock.pausedSince() == null ? "" : clock.pausedSince().toString(),
                    Long.toString(clock.paused().toSeconds()), clock.project(), clock.activity(), Boolean.toString(clock.autoPaused()));
        }
        vault.write(accountFile(userId), out.toString());
    }

    private static String accountFile(String userId) {
        if (!SAFE_ID.matcher(userId).matches()) {
            throw new IllegalArgumentException("invalid user id");
        }
        return "accounts/" + userId + ".dat";
    }

    private static void parse(String file, String content, RecordHandler handler) throws StorageException {
        int lineNumber = 0;
        try {
            for (var line : content.split("\n")) {
                lineNumber++;
                if (!line.isBlank()) {
                    handler.accept(LineCodec.split(line));
                }
            }
        } catch (RuntimeException e) {
            throw new StorageException("error.storage.corrupt", file + ":" + lineNumber, e);
        }
    }

    private static void line(StringBuilder out, String... fields) {
        out.append(LineCodec.join(fields)).append('\n');
    }

    private static Instant instant(String millis) {
        return millis.isEmpty() ? null : Instant.ofEpochMilli(Long.parseLong(millis));
    }

    private static EnumSet<DayOfWeek> days(String csv) {
        var set = EnumSet.noneOf(DayOfWeek.class);
        for (var part : csv.split(",")) {
            if (!part.isBlank()) {
                set.add(DayOfWeek.of(Integer.parseInt(part.strip())));
            }
        }
        return set;
    }

    @FunctionalInterface
    private interface RecordHandler {
        void accept(List<String> fields);
    }
}
