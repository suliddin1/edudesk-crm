package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ChildMood;
import az.edudesk.model.MealStatus;
import az.edudesk.repository.BranchRepository;
import az.edudesk.repository.KindergartenReportRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KindergartenReportServiceTest {

    private AuthService authService;
    private SessionManager sessionManager;
    private KindergartenReportService service;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("kg_service_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        service = new KindergartenReportService(
                new KindergartenReportRepository(db),
                new BranchRepository(db),
                sessionManager
        );
    }

    @Test
    void detectsBranchModeRecordsDailyReportsComputesSummaryAndNotifiesParent() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertFalse(service.isActiveBranchKindergarten(), "Branch 1 is TRAINING_CENTER");

        sessionManager.setActiveBranchId(2L);
        assertTrue(service.isActiveBranchKindergarten(), "Branch 2 is KINDERGARTEN");

        sessionManager.setActiveBranchId(1L);
        LocalDate date = LocalDate.of(2026, 12, 22);

        KindergartenReportService.DailyReportSaveResult r1 = service.saveDailyReport(
                1L, date, MealStatus.FULL, "Sup və meyvə", 90, "Sakit yatdı",
                ChildMood.HAPPY, "Lego və rəsm", "Əla gün idi", true
        );
        assertTrue(r1.parentNotified());
        assertEquals("Murad Həsənov", r1.report().studentName());

        KindergartenReportService.DailyReportSaveResult r2 = service.saveDailyReport(
                2L, date, MealStatus.PARTIAL, "Yarım porsiya", 60, "",
                ChildMood.TIRED, "Nağıl saatı", "", false
        );
        assertFalse(r2.parentNotified());

        KindergartenReportService.KindergartenDailySummary summary = service.summarizeForDate(date);
        assertEquals(2, summary.totalReports());
        assertEquals(1, summary.fullMealCount());
        assertEquals(75.0, summary.averageNapMinutes());
        assertEquals(1, summary.happyOrCalmCount());

        String formatted = KindergartenReportService.formatWhatsAppSummary(r1.report());
        assertTrue(formatted.contains("Murad Həsənov"));
        assertTrue(formatted.contains("Tam yedi"));
        assertTrue(formatted.contains("90 dəq"));
    }

    @Test
    void blocksParentFromRecordingReportsAndRejectsInvalidNapMinutes() throws Exception {
        authService.login("reshad.hasanov@mail.az", "parent123");
        assertThrows(SecurityException.class, () -> service.saveDailyReport(
                1L, LocalDate.of(2026, 12, 22), MealStatus.FULL, "", 60, "",
                ChildMood.CALM, "", "", false
        ));

        authService.logout();
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertThrows(IllegalArgumentException.class, () -> service.saveDailyReport(
                1L, LocalDate.of(2026, 12, 22), MealStatus.FULL, "", -10, "",
                ChildMood.CALM, "", "", false
        ));
    }
}
