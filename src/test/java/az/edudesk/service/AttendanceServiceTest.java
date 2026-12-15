package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.AttendanceSheetRow;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.repository.AttendanceRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttendanceServiceTest {

    private DatabaseManager db;
    private AuthService authService;
    private AttendanceService attendanceService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        db = DatabaseManager.forFile(tempDir.resolve("attendance_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        attendanceService = new AttendanceService(new AttendanceRepository(db), sessionManager);
    }

    @Test
    void teacherCanSaveBulkRollCallAndQueueParentAbsenceAlerts() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertTrue(attendanceService.canRecordAttendance());

        LocalDate date = LocalDate.of(2026, 12, 15);
        AttendanceService.RollCallSaveResult result = attendanceService.saveManualRollCall(
                1L,
                date,
                Map.of(1L, AttendanceStatus.PRESENT, 2L, AttendanceStatus.ABSENT),
                Map.of(2L, "Xəstə olduğu üçün gəlmədi")
        );

        assertEquals(2, result.savedCount());
        assertEquals(1, result.absenceAlertsQueued());

        List<AttendanceSheetRow> savedSheet = attendanceService.loadRollCallSheet(1L, date);
        assertEquals(2, savedSheet.size());
        assertTrue(savedSheet.stream().anyMatch(r -> r.studentId() == 2L && r.status() == AttendanceStatus.ABSENT));

        // Verify absence notification was persisted to notifications table
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM notifications WHERE template_code = 'ATTENDANCE_ABSENT'")) {
            assertTrue(rs.next());
            assertEquals(1, rs.getInt(1));
        }

        // One-click mark all present on a new date
        AttendanceService.RollCallSaveResult allPresent = attendanceService.markAllPresent(1L, LocalDate.of(2026, 12, 16));
        assertEquals(2, allPresent.savedCount());
        assertEquals(0, allPresent.absenceAlertsQueued());
    }

    @Test
    void parentRoleCannotRecordAttendance() throws Exception {
        authService.login("reshad.hasanov@mail.az", "parent123");
        assertFalse(attendanceService.canRecordAttendance());

        assertThrows(SecurityException.class, () -> attendanceService.saveManualRollCall(
                1L, LocalDate.of(2026, 12, 15), Map.of(1L, AttendanceStatus.PRESENT), Map.of()
        ));
    }
}
