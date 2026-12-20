package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Exam;
import az.edudesk.model.GroupExamBenchmark;
import az.edudesk.model.LeaderboardEntry;
import az.edudesk.model.StudentProgressPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExamAnalyticsRepositoryTest {

    private ExamRepository examRepository;
    private ExamAnalyticsRepository analyticsRepository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("exam_analytics_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        examRepository = new ExamRepository(db);
        analyticsRepository = new ExamAnalyticsRepository(db);
    }

    @Test
    void buildsChronologicalStudentProgressAndRankedLeaderboardWithTrends() throws Exception {
        // Seeded Exam #1 (2026-12-05, JAVA-2026-A): Murad 92.0, Ləman 85.5 (group avg = 88.8)
        // Add Exam #2 (2026-12-19, JAVA-2026-A): Murad 96.0, Ləman 94.0 (group avg = 95.0)
        Exam exam2 = examRepository.createExam(new Exam(0L, 1L, 1L, "Java Collections Sınağı #2", "2026-12-19", 100.0));
        examRepository.upsertScoresBatch(exam2.id(), Map.of(1L, 96.0, 2L, 94.0), Map.of());

        List<StudentProgressPoint> muradProgress = analyticsRepository.findStudentProgress(1L, 1L, 1L);
        assertEquals(2, muradProgress.size());
        assertEquals(92.0, muradProgress.get(0).studentPct());
        assertEquals(88.8, muradProgress.get(0).groupAveragePct());
        assertEquals(3.2, muradProgress.get(0).deltaFromGroupAvgPct());
        assertEquals(96.0, muradProgress.get(1).studentPct());
        assertEquals(95.0, muradProgress.get(1).groupAveragePct());

        List<LeaderboardEntry> board = analyticsRepository.buildLeaderboard(1L, 1L, 10);
        assertEquals(2, board.size());
        // #1 Murad: avg 94.0%, trend +4.0%
        assertEquals(1, board.get(0).rank());
        assertEquals("Murad Həsənov", board.get(0).studentName());
        assertEquals(94.0, board.get(0).averagePct());
        assertEquals(4.0, board.get(0).trendDeltaPct());
        assertEquals("A", board.get(0).letterGrade());

        // #2 Ləman: avg 89.8%, trend +8.5%
        assertEquals(2, board.get(1).rank());
        assertEquals("Ləman İsmayılova", board.get(1).studentName());
        assertEquals(89.8, board.get(1).averagePct());
        assertEquals(8.5, board.get(1).trendDeltaPct());
        assertEquals("B", board.get(1).letterGrade());
    }

    @Test
    void computesMultiGroupBenchmarksAndEctsPassRates() throws Exception {
        // Add IELTS exam where student #3 scores 45/100 (below 51% ECTS pass threshold)
        Exam ieltsExam = examRepository.createExam(new Exam(0L, 1L, 2L, "IELTS Listening Mock #1", "2026-12-18", 100.0));
        examRepository.upsertScoresBatch(ieltsExam.id(), Map.of(3L, 45.0), Map.of());

        List<GroupExamBenchmark> benchmarks = analyticsRepository.findGroupBenchmarks(1L);
        assertEquals(2, benchmarks.size());
        assertEquals("JAVA-2026-A", benchmarks.get(0).groupName());
        assertEquals(100.0, benchmarks.get(0).passRatePct());
        assertTrue(benchmarks.get(0).averagePct() > 85.0);

        assertEquals("IELTS-INT-03", benchmarks.get(1).groupName());
        assertEquals(45.0, benchmarks.get(1).averagePct());
        assertEquals(0.0, benchmarks.get(1).passRatePct());
    }
}
