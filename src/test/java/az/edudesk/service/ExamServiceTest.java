package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Exam;
import az.edudesk.model.ExamScoreRow;
import az.edudesk.repository.ExamRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExamServiceTest {

    private AuthService authService;
    private ExamService examService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("exam_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        examService = new ExamService(new ExamRepository(db), sessionManager);
    }

    @Test
    void teacherCreatesExamGradesStudentsExportsAndReImportsCsv(@TempDir Path tempDir) throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertTrue(examService.canManageExams());
        assertFalse(examService.canDeleteExams());

        Exam created = examService.createExam(1L, "SQLite & JDBC Praktiki İmtahan", LocalDate.of(2026, 12, 20), 100.0);
        assertTrue(created.id() > 0);

        ExamService.GradeSaveResult saveResult = examService.saveGrades(
                created.id(),
                Map.of(1L, 96.0, 2L, 84.0),
                Map.of(1L, "İdeal SQL sorğuları", 2L, "JOIN mövzusu yaxşıdır"),
                true
        );
        assertEquals(2, saveResult.savedCount());
        assertEquals(2, saveResult.notificationsQueued());

        // Export CSV and verify content
        Path exported = tempDir.resolve("jdbc-exam.csv");
        examService.exportGradesToCsv(created.id(), exported);
        String csvText = Files.readString(exported, StandardCharsets.UTF_8);
        assertTrue(csvText.contains("ED-STU-00001001"));
        assertTrue(csvText.contains("96.00"));

        // Import updated compact CSV including one unenrolled student (ED-STU-00001003 is in IELTS group)
        Path importFile = tempDir.resolve("updated-scores.csv");
        Files.writeString(importFile, """
                QR Token,Score,Remarks
                ED-STU-00001001,98.5,Yenilənmiş bal
                ED-STU-00001003,75.0,Başqa qrup tələbəsi
                """, StandardCharsets.UTF_8);

        ExamService.CsvImportSummary summary = examService.importGradesFromCsv(created.id(), importFile, false);
        assertEquals(1, summary.importedCount());
        assertEquals(1, summary.skippedCount());
        assertEquals(1, summary.errors().size());

        List<ExamScoreRow> updatedSheet = examService.loadGradingSheet(created.id());
        assertTrue(updatedSheet.stream().anyMatch(r -> r.studentId() == 1L && r.score() == 98.5));
    }

    @Test
    void enforcesRbacAndScoreRangeValidation() throws Exception {
        authService.login("reshad.hasanov@mail.az", "parent123");
        assertFalse(examService.canManageExams());
        assertThrows(SecurityException.class, () -> examService.createExam(1L, "Unauthorized", LocalDate.now(), 100.0));

        authService.login("admin@edudesk.az", "admin123");
        assertTrue(examService.canDeleteExams());
        assertThrows(IllegalArgumentException.class, () -> examService.saveGrades(
                1L, Map.of(1L, 105.0), Map.of(), false
        ));
    }
}
