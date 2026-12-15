package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.AttendanceRecord;
import az.edudesk.model.AttendanceSheetRow;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.GroupAttendanceStats;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttendanceRepositoryTest {

    private AttendanceRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("attendance_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new AttendanceRepository(db);
    }

    @Test
    void loadsSeededRollCallSheetAndBlankSheetForNewDate() throws Exception {
        List<AttendanceSheetRow> dec1 = repository.loadRollCallSheet(1L, "2026-12-01");
        assertEquals(2, dec1.size());
        // Sorted alphabetically: Ləman İsmayılova (LATE, manual), Murad Həsənov (PRESENT, QR)
        assertEquals(AttendanceStatus.LATE, dec1.get(0).status());
        assertFalse(dec1.get(0).viaQr());
        assertEquals(AttendanceStatus.PRESENT, dec1.get(1).status());
        assertTrue(dec1.get(1).viaQr());

        List<AttendanceSheetRow> freshDate = repository.loadRollCallSheet(1L, "2026-12-15");
        assertEquals(2, freshDate.size());
        assertNull(freshDate.get(0).status());
        assertFalse(freshDate.get(0).isRecorded());
    }

    @Test
    void upsertsBatchIdempotentlyAndComputesGroupStats() throws Exception {
        List<AttendanceRecord> batch = List.of(
                new AttendanceRecord(0L, 1L, 1L, 1L, "2026-12-15", AttendanceStatus.PRESENT, false, 2L, ""),
                new AttendanceRecord(0L, 1L, 1L, 2L, "2026-12-15", AttendanceStatus.ABSENT, false, 2L, "Xəstədir")
        );
        assertEquals(2, repository.upsertBatch(batch));

        // Overwrite student #2 to EXCUSED on the same date without creating duplicate rows
        repository.upsertSingle(new AttendanceRecord(
                0L, 1L, 1L, 2L, "2026-12-15", AttendanceStatus.EXCUSED, false, 2L, "Arayış təqdim olundu"
        ));

        GroupAttendanceStats stats = repository.computeGroupStats(1L);
        assertEquals(4, stats.totalRecorded());
        assertEquals(2, stats.presentCount());
        assertEquals(1, stats.lateCount());
        assertEquals(1, stats.excusedCount());
        assertEquals(75.0, stats.attendanceRatePct());
        assertEquals(2, repository.findByStudent(1L, 10).size());
    }
}
