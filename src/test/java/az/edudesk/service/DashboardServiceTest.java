package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.DashboardMetrics;
import az.edudesk.repository.DashboardRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DashboardServiceTest {

    @Test
    void loadsSnapshotForFixedClockDate(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("dashboard_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        // 2026-12-08 is a Tuesday (dayOfWeek = 2 -> IELTS-INT-03 scheduled)
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);
        DashboardService service = new DashboardService(new DashboardRepository(db), fixedClock);

        DashboardMetrics metrics = service.getCurrentSnapshot(1L);
        assertEquals(3, metrics.activeStudents());
        assertEquals(532.0, metrics.monthlyRevenueAzn());
        assertEquals(1, metrics.todaysLessons().size());
        assertEquals("IELTS-INT-03", metrics.todaysLessons().get(0).groupName());

        // 2026-12-07 is a Monday (dayOfWeek = 1 -> JAVA-2026-A scheduled)
        DashboardMetrics monday = service.getSnapshotForDate(1L, LocalDate.of(2026, 12, 7));
        assertEquals("JAVA-2026-A", monday.todaysLessons().get(0).groupName());
    }
}
