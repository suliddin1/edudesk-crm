package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.DebtOverview;
import az.edudesk.model.DebtStatus;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.StudentDebtRecord;
import az.edudesk.repository.DebtRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebtServiceTest {

    private AuthService authService;
    private DebtService debtService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("debt_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-19T08:00:00Z"), ZoneOffset.UTC);
        debtService = new DebtService(new DebtRepository(db), sessionManager, fixedClock, 10);
    }

    @Test
    void listsDebtorsSendsSingleAndBulkRemindersAndComputesOverview() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(debtService.canSendReminders());

        YearMonth dec = YearMonth.of(2026, 12);
        DebtOverview overview = debtService.getDebtOverview(dec);
        assertEquals(1, overview.overdueCount());
        assertEquals(171.0, overview.totalOutstandingDebtAzn());

        List<StudentDebtRecord> overdueOnly = debtService.listMonthlyBalances(dec, true, true, null);
        assertEquals(1, overdueOnly.size());
        assertEquals(DebtStatus.OVERDUE, overdueOnly.get(0).status());

        // Single reminder for Tural (#3, group #2)
        assertTrue(debtService.sendDebtReminder(dec, 3L, 2L, NotificationChannel.WHATSAPP));

        // Paid student (#1 Murad) cannot receive a debt reminder
        assertThrows(IllegalStateException.class,
                () -> debtService.sendDebtReminder(dec, 1L, 1L, NotificationChannel.SMS));

        // 1-click bulk reminders for January 2027 (all 3 students unpaid, not yet overdue on Dec 19)
        YearMonth jan2027 = YearMonth.of(2027, 1);
        DebtService.BulkReminderResult bulkAll = debtService.sendBulkReminders(jan2027, false, NotificationChannel.SMS);
        assertEquals(3, bulkAll.targetedDebtors());
        assertEquals(3, bulkAll.notificationsQueued());
        assertEquals(703.0, bulkAll.totalDebtCoveredAzn());

        // Overdue-only for future month Jan 2027 should target 0 students
        DebtService.BulkReminderResult bulkOverdueFuture = debtService.sendBulkReminders(jan2027, true, NotificationChannel.WHATSAPP);
        assertEquals(0, bulkOverdueFuture.targetedDebtors());
    }

    @Test
    void forbidsTeacherAndParentFromSendingDebtReminders() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertFalse(debtService.canSendReminders());
        assertThrows(SecurityException.class,
                () -> debtService.sendBulkReminders(YearMonth.of(2026, 12), true, NotificationChannel.WHATSAPP));

        authService.login("reshad.hasanov@mail.az", "parent123");
        assertFalse(debtService.canSendReminders());
        assertThrows(SecurityException.class,
                () -> debtService.sendDebtReminder(YearMonth.of(2026, 12), 3L, 2L, NotificationChannel.SMS));
    }
}
