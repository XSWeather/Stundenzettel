package dev.yooproject.demo;

import dev.yooproject.model.Contract;
import dev.yooproject.model.DayType;
import dev.yooproject.model.EntrySource;
import dev.yooproject.model.FederalState;
import dev.yooproject.model.OrgSettings;
import dev.yooproject.model.SecuritySettings;
import dev.yooproject.model.Structure;
import dev.yooproject.model.TimeEntry;
import dev.yooproject.model.WorkDay;
import dev.yooproject.security.Crypto;
import dev.yooproject.security.MasterKey;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.service.AuthService;
import dev.yooproject.service.Timesheet;
import dev.yooproject.storage.AccountData;
import dev.yooproject.storage.Repository;
import dev.yooproject.storage.Storage;
import dev.yooproject.storage.StructureStore;
import dev.yooproject.storage.Vault;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Fills an empty data folder with a small sample team so the program can be tried out right away
 * ({@code run.cmd demo} / {@code ./run.sh demo}). Never touches a folder that already has accounts.
 */
public final class DemoData {

    public static final String PASSWORD = "Demo-Zugang-2026";
    public static final String ADMIN_EMAIL = "anna@demo.de";

    private DemoData() {
    }

    public static void seed(Path directory) throws Exception {
        var random = new SecureRandom();
        var clock = Clock.systemDefaultZone();
        var crypto = new Crypto(MasterKey.loadOrCreate(directory.resolve("key.bin"), random), random);
        var storage = Storage.open(directory, clock);
        try {
            var vault = new Vault(storage, crypto);
            var repository = new Repository(vault);
            var auth = new AuthService(repository, new PasswordHasher(random), random, clock);
            if (auth.hasUsers()) {
                return;
            }
            var org = OrgSettings.defaults(crypto.token(32));
            repository.saveOrg(new OrgSettings("Muster GmbH", org.idleMinutes(), true, false, org.dailyLimit(),
                    org.delivery(), SecuritySettings.defaults()));
            var rules = SecuritySettings.defaults();
            var pw = PASSWORD.toCharArray();
            var anna = auth.register("Anna Becker", ADMIN_EMAIL, pw, rules, null);
            var max = auth.register("Max Weber", "max@demo.de", pw, rules, null);
            var lena = auth.register("Lena Fischer", "lena@demo.de", pw, rules, null);
            var tom = auth.register("Tom Schulz", "tom@demo.de", pw, rules, null);

            var web = Structure.newId();
            var app = Structure.newId();
            var support = Structure.newId();
            var internal = Structure.newId();
            var dev = Structure.newId();
            var design = Structure.newId();
            var today = LocalDate.now(clock);
            var structure = Structure.empty()
                    .withGroup(new Structure.Group(dev, "Entwicklung", ""))
                    .withGroup(new Structure.Group(design, "Design", ""))
                    .withProject(new Structure.Project(web, "Website-Relaunch", "Neues Corporate-Design und CMS",
                            Duration.ofHours(450), 4_275_000, 9_500, "EUR", today.plusDays(45), false, List.of()))
                    .withProject(new Structure.Project(app, "Mobile App", "iOS und Android",
                            Duration.ofHours(700), 7_000_000, 10_000, "EUR", today.plusDays(90), false, List.of()))
                    .withProject(new Structure.Project(support, "Kundensupport", "Tickets und Wartung",
                            Duration.ofHours(360), 0, 0, "EUR", null, false, List.of()))
                    .withProject(new Structure.Project(internal, "Intern", "Meetings, Weiterbildung",
                            Duration.ZERO, 0, 0, "EUR", null, false, List.of()));
            for (var p : List.of(web, app, support, internal)) {
                structure = structure.withAssignment(new Structure.Assignment(p, Structure.Scope.EVERYONE, ""), true);
            }
            structure = structure.withMembership(max.id(), dev, true).withMembership(tom.id(), dev, true)
                    .withMembership(lena.id(), design, true);
            new StructureStore(vault).save(structure);

            var users = List.of(anna, max, lena, tom);
            var contracts = List.of(
                    new Contract(Duration.ofHours(40), weekdays(), 30, FederalState.BE),
                    new Contract(Duration.ofHours(40), weekdays(), 30, FederalState.BE),
                    new Contract(Duration.ofHours(24), Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
                            DayOfWeek.WEDNESDAY), 28, FederalState.BE),
                    new Contract(Duration.ofHours(40), weekdays(), 30, FederalState.BE));
            var names = List.of(web, app, support, internal);
            var projectNames = List.of("Website-Relaunch", "Mobile App", "Kundensupport", "Intern");
            var tasks = List.of("Startseite und Navigation", "Login-Flow", "Tickets bearbeiten", "Team-Meeting",
                    "Code-Review", "Wireframes", "API-Anbindung", "Dokumentation", "Kundenabstimmung");
            for (int u = 0; u < users.size(); u++) {
                var rnd = new Random(42 + u);
                var data = new AccountData(contracts.get(u), AccountData.fresh().preferences(), List.of(), java.util.Map.of(),
                        List.of(), null);
                var sheet = new Timesheet(data, users.get(u).name(), false, clock);
                var day = today.minusDays(75);
                while (!day.isAfter(today.minusDays(1))) {
                    var d = day;
                    day = day.plusDays(1);
                    if (!contracts.get(u).workDays().contains(d.getDayOfWeek()) || sheet.holidays().isHoliday(d)) {
                        continue;
                    }
                    try {
                        if (u == 1 && !d.isBefore(today.minusDays(40)) && !d.isAfter(today.minusDays(36))) {
                            sheet.put(WorkDay.empty(d).withType(DayType.VACATION));
                        } else if (u == 3 && d.equals(today.minusDays(12))) {
                            sheet.put(WorkDay.empty(d).withType(DayType.SICK));
                        } else {
                            int pa = (u + rnd.nextInt(3)) % 4;
                            int pb = (pa + 1 + rnd.nextInt(3)) % 4;
                            var start = LocalTime.of(8, 0).plusMinutes(rnd.nextInt(3) * 15);
                            var mid = LocalTime.of(12, 0);
                            var back = LocalTime.of(12, 30);
                            var end = LocalTime.of(16, 15).plusMinutes(rnd.nextInt(4) * 15 + (u % 2) * 30);
                            var wd = WorkDay.empty(d)
                                    .withType(rnd.nextInt(6) == 0 ? DayType.HOME_OFFICE : DayType.WORK)
                                    .plus(new TimeEntry(start, mid, Duration.ZERO, projectNames.get(pa),
                                            tasks.get(rnd.nextInt(tasks.size())), EntrySource.CLOCK))
                                    .plus(new TimeEntry(back, end, Duration.ZERO, projectNames.get(pb),
                                            tasks.get(rnd.nextInt(tasks.size())), EntrySource.CLOCK));
                            sheet.put(wd);
                        }
                    } catch (RuntimeException ignored) {
                        // a demo day that violates a rule is simply skipped
                    }
                }
                if (u == 2) {
                    var from = today.plusDays(14);
                    for (int i = 0; i < 14; i++) {
                        var d = from.plusDays(i);
                        if (contracts.get(u).workDays().contains(d.getDayOfWeek())) {
                            try {
                                sheet.put(WorkDay.empty(d).withType(DayType.VACATION_PENDING));
                            } catch (RuntimeException ignored) {
                                // future days may be refused; the request is optional
                            }
                        }
                    }
                }
                repository.saveAccount(users.get(u).id(), sheet.snapshot());
            }
        } finally {
            storage.close();
        }
    }

    private static Set<DayOfWeek> weekdays() {
        return Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);
    }
}
