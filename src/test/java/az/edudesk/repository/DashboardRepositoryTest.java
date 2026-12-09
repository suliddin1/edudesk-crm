package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.DashboardMetrics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DashboardRepositoryTest {

    private DashboardRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("dashboard_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new DashboardRepository(db);
    }

    @Test
    void aggregatesSeededBranchKpisRevenueAndSchedules() throws Exception {
        DashboardMetrics metrics = repository.loadBranchMetrics(1L, "2026-12", 1);

        assertEquals(3, metrics.activeStudents());
        assertEquals(2, metrics.activeTeachers());
        assertEquals(2, metrics.activeGroups());
        assertEquals(2, metrics.openLeads());
        assertEquals(532.0, metrics.monthlyRevenueAzn());
        assertEquals(100.0, metrics.attendanceRatePct());
        assertEquals(1, metrics.attendanceBreakdown().get(AttendanceStatus.PRESENT));
        assertEquals(1, metrics.attendanceBreakdown().get(AttendanceStatus.LATE));
        assertEquals(532.0, metrics.revenueByMonth().get("2026-12"));

        assertEquals(1, metrics.todaysLessons().size());
        assertEquals("JAVA-2026-A", metrics.todaysLessons().get(0).groupName());

        assertFalse(metrics.recentNotifications().isEmpty());
        assertTrue(metrics.recentNotifications().get(0).messageBody().contains("Murad"));
    }

    @Test
    void returnsZeroMetricsForEmptyBranch() throws Exception {
        DashboardMetrics metrics = repository.loadBranchMetrics(2L, "2026-12", 1);

        assertEquals(0, metrics.activeStudents());
        assertEquals(0.0, metrics.monthlyRevenueAzn());
        assertEquals(0.0, metrics.attendanceRatePct());
        assertTrue(metrics.todaysLessons().isEmpty());
    }
}
