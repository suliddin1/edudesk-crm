package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Exam;
import az.edudesk.model.GroupExamBenchmark;
import az.edudesk.model.LeaderboardEntry;
import az.edudesk.repository.ExamAnalyticsRepository;
import az.edudesk.repository.ExamRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExamAnalyticsServiceTest {

    private AuthService authService;
    private ExamService examService;
    private ExamAnalyticsService analyticsService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("exam_analytics_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        examService = new ExamService(new ExamRepository(db), sessionManager);
        analyticsService = new ExamAnalyticsService(new ExamAnalyticsRepository(db), sessionManager);
    }

    @Test
    void computesProgressReportLeaderboardGroupBenchmarksAndAtRiskDetection() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");

        Exam secondJava = examService.createExam(1L, "Java Streams Sınağı #2", LocalDate.of(2026, 12, 20), 100.0);
        examService.saveGrades(secondJava.id(), Map.of(1L, 98.0, 2L, 88.0), Map.of(), false);

        Exam ieltsMock = examService.createExam(2L, "IELTS Writing Mock", LocalDate.of(2026, 12, 20), 100.0);
        examService.saveGrades(ieltsMock.id(), Map.of(3L, 52.0), Map.of(), false);

        ExamAnalyticsService.StudentProgressReport murad = analyticsService.getStudentProgress(1L, 1L);
        assertTrue(murad.hasData());
        assertEquals(2, murad.points().size());
        assertEquals(95.0, murad.averagePct());
        assertEquals(98.0, murad.latestPct());
        assertEquals(6.0, murad.trendDeltaPct());
        assertEquals(2, murad.aboveGroupAvgCount());

        // Student #3 has no exams in group #1
        assertFalse(analyticsService.getStudentProgress(3L, 1L).hasData());

        List<LeaderboardEntry> allBoard = analyticsService.getLeaderboard(null, 10);
        assertEquals(3, allBoard.size());
        assertEquals("Murad Həsənov", allBoard.get(0).studentName());

        List<GroupExamBenchmark> benchmarks = analyticsService.getGroupBenchmarks();
        assertEquals(2, benchmarks.size());
        assertEquals("JAVA-2026-A", benchmarks.get(0).groupName());

        List<LeaderboardEntry> atRisk = analyticsService.findAtRiskStudents(null, 61.0);
        assertEquals(1, atRisk.size());
        assertEquals("Tural Babayev", atRisk.get(0).studentName());
    }

    @Test
    void requiresAuthenticatedSessionForAnalytics() {
        assertThrows(IllegalStateException.class, () -> analyticsService.getLeaderboard(null, 10));
    }
}
