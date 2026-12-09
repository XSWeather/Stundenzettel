package dev.yooproject.service;

import dev.yooproject.model.ClockState;
import dev.yooproject.model.Contract;
import dev.yooproject.model.Preferences;
import dev.yooproject.model.Role;
import dev.yooproject.model.Structure;
import dev.yooproject.model.User;
import dev.yooproject.model.WorkDay;
import dev.yooproject.storage.AccountData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static dev.yooproject.testing.Days.day;
import static dev.yooproject.testing.Days.entry;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Projektbudgets")
class ProjectBudgetsTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 11, 0);
    private static final User ANNA = user("Anna");
    private static final User BORIS = user("Boris");

    private static User user(String name) {
        return new User(java.util.UUID.randomUUID().toString(), name.toLowerCase() + "@firma.de", name, Role.EMPLOYEE,
                "x", true, 0, null, Instant.EPOCH);
    }

    private static Structure.Project website(Duration hours, long budgetCents, long rateCents) {
        return new Structure.Project("11111111-1111-1111-1111-111111111111", "Website")
                .withBudget("", hours, budgetCents, rateCents, "EUR", LocalDate.of(2027, 3, 31), false);
    }

    private static ProjectBudgets.Account account(User user, ClockState clock, WorkDay... days) {
        return new ProjectBudgets.Account(user, new AccountData(Contract.standard(), Preferences.defaults(),
                List.of(days), Map.of(), List.of(), clock));
    }

    private static WorkDay websiteDay(String date, String... specs) {
        var day = WorkDay.empty(LocalDate.parse(date));
        for (var spec : specs) {
            day = day.plus(entry(spec, "Website"));
        }
        return day;
    }

    private static ProjectBudgets.Usage usage(Structure.Project project, ProjectBudgets.Account... accounts) {
        var report = ProjectBudgets.compute(Structure.empty().withProject(project), List.of(accounts), List.of(), NOW);
        return report.of(project.id()).orElseThrow();
    }

    @Test
    @DisplayName("Stunden aller Personen und die laufende Uhr werden addiert")
    void sumsAllPeopleAndRunningClock() {
        var project = website(Duration.ofHours(100), 0, 8_000);
        var running = ClockState.startingAt(LocalDateTime.of(2026, 12, 8, 9, 0), "website", "");
        var u = usage(project,
                account(ANNA, null, websiteDay("2026-12-01", "08:00-12:00", "13:00-15:00")),
                account(BORIS, running));
        assertEquals(Duration.ofHours(6), u.spent());
        assertEquals(Duration.ofHours(2), u.running());
        assertEquals(Duration.ofHours(8), u.total());
        assertEquals(8 * 8_000, u.costCents());
        assertEquals(0.08, u.hourRatio(), 1e-9);
        assertEquals(ProjectBudgets.Level.OK, u.level());
        assertEquals(Duration.ofHours(92), u.remaining().orElseThrow());
        assertEquals(2, u.byUser().size());
    }

    @ParameterizedTest(name = "{0} h von 10 h → {1}")
    @CsvSource({"7, OK", "8, WARNING", "9, WARNING", "10, EXCEEDED", "12, EXCEEDED"})
    @DisplayName("Ampel: ab 80 % gelb, ab 100 % rot")
    void levels(int hours, ProjectBudgets.Level expected) {
        var project = website(Duration.ofHours(10), 0, 0);
        var day = websiteDay("2026-12-01", "06:00-" + String.format("%02d:00", 6 + hours));
        assertEquals(expected, usage(project, account(ANNA, null, day)).level());
    }

    @Test
    @DisplayName("Ohne Grenzen kein Ampelstatus")
    void noLimit() {
        var u = usage(website(Duration.ZERO, 0, 0), account(ANNA, null, websiteDay("2026-12-01", "08:00-12:00")));
        assertEquals(ProjectBudgets.Level.NO_LIMIT, u.level());
        assertTrue(u.remaining().isEmpty());
    }

    @Test
    @DisplayName("Geldbudget 10 000 € bei 80 €/h reicht für 125 h; strengere Grenze gilt")
    void moneyBudgetTurnsIntoHours() {
        var project = website(Duration.ofHours(200), 1_000_000, 8_000);
        assertEquals(Duration.ofHours(125), project.hoursFromMoney());
        assertEquals(Duration.ofHours(125), project.effectiveHourLimit());
        var tighter = website(Duration.ofHours(100), 1_000_000, 8_000);
        assertEquals(Duration.ofHours(100), tighter.effectiveHourLimit());
    }

    @Test
    @DisplayName("Kosten werden kaufmännisch auf Cent gerundet")
    void costRounding() {
        var project = website(Duration.ZERO, 0, 9_999);
        var u = usage(project, account(ANNA, null, websiteDay("2026-12-01", "08:00-08:20")));
        assertEquals(3_333, u.costCents(), "20 min × 99,99 €/h = 33,33 €");
    }

    @Test
    @DisplayName("Nach Umbenennen zählt die alte Zeit weiter; unbekannte Projekte werden gesammelt")
    void renamesAndUnknownProjects() {
        var project = website(Duration.ofHours(10), 0, 0).renamed("Website 2027");
        var day = WorkDay.empty(LocalDate.of(2026, 12, 1))
                .plus(entry("08:00-10:00", "Website"))
                .plus(entry("10:00-11:00", "WEBSITE 2027"))
                .plus(entry("11:00-12:00", ""))
                .plus(entry("12:00-13:00", "Sonstiges"));
        var report = ProjectBudgets.compute(Structure.empty().withProject(project), List.of(account(ANNA, null, day)),
                List.of(), NOW);
        assertEquals(Duration.ofHours(3), report.of(project.id()).orElseThrow().total());
        assertEquals(Duration.ofHours(1), report.unassigned());
        assertEquals(Duration.ofHours(1), report.unknownProjects().get("Sonstiges"));
    }

    @Test
    @DisplayName("Prognose: bei 2 h/Tag reichen 10 h Rest noch 5 Tage")
    void runsOutForecast() {
        var project = website(Duration.ofHours(70), 0, 0);
        var days = new WorkDay[30];
        for (int i = 0; i < 30; i++) {
            days[i] = websiteDay(NOW.toLocalDate().minusDays(i).toString(), "08:00-10:00");
        }
        var u = usage(project, account(ANNA, null, days));
        assertEquals(Duration.ofHours(60), u.total());
        assertEquals(2.0, u.dailyPaceHours(), 1e-9);
        assertEquals(NOW.toLocalDate().plusDays(5), u.runsOutOn(NOW.toLocalDate()).orElseThrow());
    }

    @ParameterizedTest(name = "\"{0}\" = {1} Cent")
    @CsvSource(value = {"12 500,50|1250050", "12,500.50|1250050", "12.500|1250000", "80|8000", "0,5|50", "1 000|100000",
            "€ 99,99|9999", "|0"}, delimiter = '|')
    void parseMoney(String text, long cents) {
        assertEquals(cents, ProjectBudgets.parseMoney(text));
    }

    @Test
    void negativeMoneyIsRejected() {
        assertEquals("error.project.negative",
                assertThrows(IllegalArgumentException.class, () -> ProjectBudgets.parseMoney("-5")).getMessage());
    }
}
