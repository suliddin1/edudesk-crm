package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ChildMood;
import az.edudesk.model.KindergartenDailyReport;
import az.edudesk.model.MealStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KindergartenReportRepositoryTest {

    private KindergartenReportRepository repository;
    private NotificationRepository notificationRepository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("kg_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new KindergartenReportRepository(db);
        notificationRepository = new NotificationRepository(db);
    }

    @Test
    void upsertsQueriesAndQueuesParentWhatsAppDailyReport() throws Exception {
        LocalDate date = LocalDate.of(2026, 12, 22);

        KindergartenDailyReport created = repository.upsertReport(
                1L, 1L, date,
                MealStatus.PARTIAL, "Səhər yeməyini yarımçıq yedi",
                75, "13:00–14:15 rahat yatdı",
                ChildMood.HAPPY, "Rəsm dərnəyi və musiqi oyunu",
                "Çox fəal və gülərüz idi", 2L
        );
        assertEquals("Murad Həsənov", created.studentName());
        assertEquals(MealStatus.PARTIAL, created.mealStatus());
        assertEquals(75, created.napMinutes());

        // Upsert on same student & date updates existing row instead of duplicating
        KindergartenDailyReport updated = repository.upsertReport(
                1L, 1L, date,
                MealStatus.FULL, "Naharı tam bitirdi",
                90, "13:00–14:30 sakit yatdı",
                ChildMood.CALM, "Rəsm, musiqi və həyət gəzintisi",
                "Günü əla keçirdi", 2L
        );
        assertEquals(created.id(), updated.id());
        assertEquals(MealStatus.FULL, updated.mealStatus());
        assertEquals(90, updated.napMinutes());

        List<KindergartenDailyReport> byDate = repository.findByBranchAndDate(1L, date);
        assertEquals(1, byDate.size());
        assertEquals(ChildMood.CALM, byDate.get(0).mood());

        List<KindergartenDailyReport> history = repository.findByStudent(1L, 1L, 10);
        assertEquals(1, history.size());

        boolean queued = repository.queueParentDailyReportNotification(1L, updated, "Gündəlik Bağça Hesabatı: Murad Həsənov");
        assertTrue(queued);
        assertTrue(notificationRepository.findByBranch(1L, null, null, null, 20).stream()
                .anyMatch(n -> "KINDERGARTEN_DAILY_REPORT".equals(n.templateCode())));
    }
}
