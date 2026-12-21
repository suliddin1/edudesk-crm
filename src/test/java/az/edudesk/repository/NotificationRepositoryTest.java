package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.NotificationEntry;
import az.edudesk.model.NotificationLog;
import az.edudesk.model.NotificationStats;
import az.edudesk.model.NotificationTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificationRepositoryTest {

    private NotificationRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("notif_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new NotificationRepository(db);
    }

    @Test
    void enqueuesMarksStatusFiltersAndComputesStats() throws Exception {
        NotificationTemplate tpl = NotificationTemplate.defaultTemplates().get(0);
        String rendered = tpl.render(Map.of(
                "parentName", "Rəşad Həsənov",
                "studentName", "Murad Həsənov",
                "date", "2026-12-21",
                "groupName", "JAVA-2026-A",
                "brandName", "EduDesk CRM"
        ));
        assertTrue(rendered.contains("Murad Həsənov"));

        NotificationEntry queued = repository.enqueue(new NotificationLog(
                0L, 1L, "+994505003344", "Rəşad Həsənov", NotificationChannel.SMS,
                tpl.code(), rendered, "QUEUED"
        ));
        assertEquals("QUEUED", queued.status());

        assertTrue(repository.markStatus(queued.id(), "SENT"));
        NotificationEntry sent = repository.findById(queued.id()).orElseThrow();
        assertEquals("SENT", sent.status());
        assertNotNull(sent.sentAt());

        List<NotificationEntry> smsOnly = repository.findByBranch(1L, NotificationChannel.SMS, "SENT", "Murad", 20);
        assertEquals(1, smsOnly.size());

        NotificationStats stats = repository.computeStats(1L);
        assertEquals(2, stats.totalCount());
        assertEquals(2, stats.sentCount());
        assertEquals(1, stats.smsCount());
        assertEquals(1, stats.whatsappCount());
    }
}
