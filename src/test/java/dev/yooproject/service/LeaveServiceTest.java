package dev.yooproject.service;

import dev.yooproject.model.DayType;
import dev.yooproject.model.SecuritySettings;
import dev.yooproject.model.User;
import dev.yooproject.security.Crypto;
import dev.yooproject.security.MasterKey;
import dev.yooproject.security.PasswordHasher;
import dev.yooproject.storage.LeaveStore;
import dev.yooproject.storage.Repository;
import dev.yooproject.storage.Vault;
import dev.yooproject.testing.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static dev.yooproject.testing.Days.day;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Urlaubsanträge: beantragen, genehmigen, ablehnen")
class LeaveServiceTest {

    @TempDir
    Path dir;

    private MutableClock clock;
    private Repository repository;
    private AuthService auth;
    private LeaveService leave;
    private User admin;
    private User bob;

    @BeforeEach
    void setUp() throws Exception {
        dev.yooproject.i18n.I18n.use(dev.yooproject.i18n.Language.DE);
        clock = new MutableClock(LocalDateTime.of(2026, 12, 15, 9, 0));
        var random = new SecureRandom();
        var vault = new Vault(dir, new Crypto(MasterKey.loadOrCreate(dir.resolve("key.bin"), random), random));
        repository = new Repository(vault);
        auth = new AuthService(repository, new PasswordHasher(random), random, clock);
        admin = auth.register("Anna", "anna@firma.de", "Sicher#2026x".toCharArray(), SecuritySettings.defaults(), null);
        bob = auth.register("Bob", "bob@firma.de", "Sicher#2026x".toCharArray(), SecuritySettings.defaults(), null);
        leave = new LeaveService(repository, new LeaveStore(vault), auth::users, clock);
    }

    private Timesheet employeeSheet() throws Exception {
        var sheet = new Timesheet(repository.loadAccount(bob.id()), bob.email(), false, clock);
        sheet.vacationNeedsApproval(true);
        return sheet;
    }

    /** Bob asks for 21.12.–2.1. (Christmas holidays and the weekend do not split the request). */
    private void bobRequestsChristmas() throws Exception {
        var sheet = employeeSheet();
        var days = new java.util.ArrayList<dev.yooproject.model.WorkDay>();
        for (var d = LocalDate.of(2026, 12, 21); !d.isAfter(LocalDate.of(2027, 1, 1)); d = d.plusDays(1)) {
            if (sheet.isWorkingDay(d)) {
                days.add(sheet.day(d).withType(DayType.VACATION));
            }
        }
        sheet.putAll(days);
        repository.saveAccount(bob.id(), sheet.snapshot());
    }

    @Test
    @DisplayName("Mitarbeiter wählt Urlaub → Tag wird grau (beantragt) und zählt noch als Arbeitstag")
    void employeeVacationBecomesPending() throws Exception {
        var sheet = employeeSheet();
        sheet.put(day("2026-12-21", DayType.VACATION));
        assertEquals(DayType.VACATION_PENDING, sheet.day(LocalDate.of(2026, 12, 21)).type());
        var summary = sheet.summarize(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 21));
        assertEquals(Duration.ofHours(8), summary.target(), "pending vacation does not reduce the target yet");
        assertEquals(0, summary.vacationDays());
    }

    @Test
    void employeeCannotSetPendingByHand() throws Exception {
        var sheet = employeeSheet();
        assertThrows(IllegalArgumentException.class, () -> sheet.put(day("2026-12-21", DayType.VACATION_PENDING)));
    }

    @Test
    @DisplayName("Administratoren tragen Urlaub direkt ein")
    void adminVacationIsDirect() throws Exception {
        var sheet = new Timesheet(repository.loadAccount(admin.id()), admin.email(), false, clock);
        sheet.put(day("2026-12-21", DayType.VACATION));
        assertEquals(DayType.VACATION, sheet.day(LocalDate.of(2026, 12, 21)).type());
    }

    @Test
    @DisplayName("Zusammenhängende Tage über Wochenende und Feiertage = ein Antrag")
    void consecutiveDaysFormOneRequest() throws Exception {
        bobRequestsChristmas();
        var pending = leave.pending();
        assertEquals(1, pending.size());
        var request = pending.get(0);
        assertEquals(LocalDate.of(2026, 12, 21), request.from());
        assertEquals(LocalDate.of(2026, 12, 31), request.to());
        assertEquals(8, request.days().size(), "21.–31.12. minus weekend and 25.12. (1.1. is a holiday)");
    }

    @Test
    void separatePeriodsAreSeparateRequests() throws Exception {
        var sheet = employeeSheet();
        sheet.putAll(List.of(day("2026-12-16", DayType.VACATION), day("2026-12-21", DayType.VACATION)));
        repository.saveAccount(bob.id(), sheet.snapshot());
        assertEquals(2, leave.pending().size());
    }

    @Test
    @DisplayName("Genehmigen → echter Urlaub, Soll sinkt, Mitarbeiter wird einmal informiert")
    void approve() throws Exception {
        bobRequestsChristmas();
        var decision = leave.approve(leave.pending().get(0), admin, "");
        assertTrue(decision.approved());
        assertEquals(8, decision.days());
        var sheet = employeeSheet();
        assertEquals(DayType.VACATION, sheet.day(LocalDate.of(2026, 12, 22)).type());
        assertEquals(8, sheet.summarize(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).vacationDays());
        assertTrue(leave.pending().isEmpty());
        assertEquals(1, leave.unseen(bob.id()).size());
        leave.markSeen(bob.id());
        assertTrue(leave.unseen(bob.id()).isEmpty());
    }

    @Test
    @DisplayName("Ablehnen → normaler Arbeitstag mit Begründung im Tag")
    void reject() throws Exception {
        bobRequestsChristmas();
        var decision = leave.reject(leave.pending().get(0), admin, "Jahresabschluss");
        assertEquals(false, decision.approved());
        var day = employeeSheet().day(LocalDate.of(2026, 12, 22));
        assertEquals(DayType.WORK, day.type());
        assertEquals("Urlaub abgelehnt: Jahresabschluss", day.note());
        assertEquals("Jahresabschluss", leave.unseen(bob.id()).get(0).comment());
    }

    @Test
    void onlyAdminsDecide() throws Exception {
        bobRequestsChristmas();
        var request = leave.pending().get(0);
        assertThrows(IllegalStateException.class, () -> leave.approve(request, bob, ""));
    }

    @Test
    void decisionIsInTheAuditLog() throws Exception {
        bobRequestsChristmas();
        int before = repository.loadAccount(bob.id()).audit().size();
        leave.approve(leave.pending().get(0), admin, "");
        var audit = repository.loadAccount(bob.id()).audit();
        assertTrue(audit.size() > before);
        assertEquals(admin.email(), audit.get(audit.size() - 1).actor());
    }

}
