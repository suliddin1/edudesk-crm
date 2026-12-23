package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ExecutiveAnalyticsReport;
import az.edudesk.model.GroupPerformanceRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExecutiveAnalyticsRepositoryTest {

    private ExecutiveAnalyticsRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("exec_analytics_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new ExecutiveAnalyticsRepository(db);
    }

    @Test
    void aggregatesSeededBranchExecutiveReportCorrectly() throws Exception {
        ExecutiveAnalyticsReport report = repository.loadExecutiveReport(1L, "2026-12");

        assertEquals(1L, report.branchId());
        assertTrue(report.branchName().contains("28 May"));
        assertEquals(3, report.activeStudents());
        assertEquals(2, report.activeGroups());
        assertEquals(2, report.activeTeachers());

        // Seeded payments: 252 + 280 = 532 AZN; seeded expenses: 650 + 95 = 745 AZN
        assertEquals(532.0, report.monthlyRevenueAzn());
        assertEquals(745.0, report.monthlyExpensesAzn());
        assertEquals(-213.0, report.netProfitAzn());

        // Seeded attendance: 1 PRESENT + 1 LATE = 100.0%
        assertEquals(100.0, report.attendanceRatePct());
        // Seeded exams: (92.0 + 85.5) / 2 = 88.75%
        assertEquals(88.75, report.averageExamPct());
        assertEquals(2, report.totalLeads());
        assertEquals(0, report.enrolledLeads());
        assertEquals(0.0, report.crmConversionPct());

        assertFalse(report.financialTrend().isEmpty());
        assertEquals("2026-12", report.financialTrend().get(0).billingMonth());
        assertEquals(100.0, report.attendanceTrendByMonth().get("2026-12"));

        assertEquals(2, report.groupPerformance().size());
        GroupPerformanceRow topGroup = report.groupPerformance().get(0);
        assertEquals("JAVA-2026-A", topGroup.groupName());
        assertEquals(2, topGroup.enrolledStudents());
        assertEquals(532.0, topGroup.monthlyRevenueAzn());
        assertEquals(88.75, topGroup.averageExamPct());
    }

    @Test
    void returnsCleanZeroMetricsForEmptyBranch() throws Exception {
        ExecutiveAnalyticsReport report = repository.loadExecutiveReport(2L, "2026-12");

        assertEquals(0, report.activeStudents());
        assertEquals(0.0, report.monthlyRevenueAzn());
        assertEquals(0.0, report.monthlyExpensesAzn());
        assertEquals(0.0, report.attendanceRatePct());
        assertEquals(0.0, report.averageExamPct());
        assertTrue(report.groupPerformance().isEmpty());
    }
}
