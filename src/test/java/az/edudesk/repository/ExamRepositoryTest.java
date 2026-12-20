package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Exam;
import az.edudesk.model.ExamScoreRow;
import az.edudesk.model.ExamSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExamRepositoryTest {

    private DatabaseManager db;
    private ExamRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        db = DatabaseManager.forFile(tempDir.resolve("exam_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new ExamRepository(db);
    }

    @Test
    void loadsSeededExamSummaryAndGradingSheetWithLetterGrades() throws Exception {
        List<ExamSummary> exams = repository.findExamSummaries(1L, null);
        assertEquals(1, exams.size());

        ExamSummary seeded = exams.get(0);
        assertEquals("Java OOP Aralıq Sınağı #1", seeded.exam().title());
        assertEquals("JAVA-2026-A", seeded.groupName());
        assertEquals(2, seeded.gradedCount());
        assertEquals(2, seeded.enrolledCount());
        assertEquals(88.75, seeded.averageScore());
        assertEquals(92.0, seeded.highestScore());

        List<ExamScoreRow> sheet = repository.loadGradingSheet(seeded.exam().id());
        assertEquals(2, sheet.size());
        // Alphabetical: Ləman İsmayılova (85.5 -> B), Murad Həsənov (92.0 -> A)
        assertEquals("B", sheet.get(0).letterGrade());
        assertEquals("A", sheet.get(1).letterGrade());
    }

    @Test
    void createsExamUpsertsBatchScoresQueuesNotificationsAndDeletes() throws Exception {
        Exam created = repository.createExam(new Exam(0L, 1L, 1L, "Spring Boot Sınağı #2", "2026-12-20", 100.0));
        assertTrue(created.id() > 0);

        List<ExamScoreRow> blankSheet = repository.loadGradingSheet(created.id());
        assertEquals(2, blankSheet.size());
        assertNull(blankSheet.get(0).score());
        assertFalse(blankSheet.get(0).isGraded());

        int saved = repository.upsertScoresBatch(
                created.id(),
                Map.of(1L, 95.0, 2L, 78.5),
                Map.of(1L, "Əla!", 2L, "REST API təkrar et")
        );
        assertEquals(2, saved);

        int queued = repository.queueExamResultNotifications(1L, created.id(), List.of(1L, 2L));
        assertEquals(2, queued);

        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM notifications WHERE template_code = 'EXAM_RESULT'")) {
            assertTrue(rs.next());
            assertEquals(2, rs.getInt(1));
        }

        assertTrue(repository.deleteExam(created.id(), 1L));
        assertTrue(repository.findById(created.id()).isEmpty());
    }
}
