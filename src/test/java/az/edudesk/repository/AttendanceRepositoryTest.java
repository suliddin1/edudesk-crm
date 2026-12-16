package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.AttendanceHistoryEntry;
import az.edudesk.model.AttendanceRecord;
import az.edudesk.model.AttendanceSheetRow;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.GroupAttendanceStats;
import az.edudesk.model.StudentAttendanceSummary;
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

    @Test
    void checksEnrollmentQueriesFilteredHistoryAndSummarizesByStudent() throws Exception {
        assertTrue(repository.isStudentEnrolledInGroup(1L, 1L));
        assertFalse(repository.isStudentEnrolledInGroup(1L, 3L));
        assertEquals("JAVA-2026-A", repository.findGroupName(1L).orElseThrow());
        assertTrue(repository.findExistingAttendance(1L, 1L, "2026-12-01").isPresent());
        assertTrue(repository.findExistingAttendance(1L, 1L, "2026-12-20").isEmpty());

        repository.upsertBatch(List.of(
                new AttendanceRecord(0L, 1L, 1L, 1L, "2026-12-10", AttendanceStatus.PRESENT, true, 2L, "QR ok"),
                new AttendanceRecord(0L, 1L, 1L, 2L, "2026-12-10", AttendanceStatus.ABSENT, false, 2L, "Gəlmədi")
        ));

        List<AttendanceHistoryEntry> qrOnlyPresent = repository.findHistory(
                1L, 1L, "2026-12-01", "2026-12-31", AttendanceStatus.PRESENT, 50
        );
        assertEquals(2, qrOnlyPresent.size());
        assertTrue(qrOnlyPresent.stream().allMatch(AttendanceHistoryEntry::viaQr));

        List<StudentAttendanceSummary> summaries = repository.summarizeByStudent(
                1L, 1L, "2026-12-01", "2026-12-31"
        );
        assertEquals(2, summaries.size());
        // Ləman İsmayılova (1 LATE, 1 ABSENT -> 50.0%, 0 QR)
        StudentAttendanceSummary leman = summaries.get(0);
        assertEquals(1, leman.lateCount());
        assertEquals(1, leman.absentCount());
        assertEquals(0, leman.qrCheckInCount());
        assertEquals(50.0, leman.attendanceRatePct());

        // Murad Həsənov (2 PRESENT, both QR -> 100.0%, 2 QR)
        StudentAttendanceSummary murad = summaries.get(1);
        assertEquals(2, murad.presentCount());
        assertEquals(2, murad.qrCheckInCount());
        assertEquals(100.0, murad.attendanceRatePct());
    }
}
