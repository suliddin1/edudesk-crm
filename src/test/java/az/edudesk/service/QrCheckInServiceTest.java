package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.AttendanceHistoryEntry;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.QrCheckInResult;
import az.edudesk.model.StudentAttendanceSummary;
import az.edudesk.model.StudentStatus;
import az.edudesk.repository.AttendanceRepository;
import az.edudesk.repository.StudentRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QrCheckInServiceTest {

    private AuthService authService;
    private StudentRepository studentRepository;
    private QrCheckInService qrCheckInService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("qr_checkin_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        studentRepository = new StudentRepository(db);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-16T18:35:10Z"), ZoneOffset.UTC);
        qrCheckInService = new QrCheckInService(
                new AttendanceRepository(db), studentRepository, sessionManager, fixedClock
        );
    }

    @Test
    void parsesQrPayloadsAndPerformsIdempotentQrCheckIn() throws Exception {
        assertEquals("ED-STU-00001001", QrCheckInService.parseQrToken("  ed-stu-00001001 "));
        assertEquals("ED-STU-00001001", QrCheckInService.parseQrToken("EDUDESK:ED-STU-00001001"));
        assertEquals("ED-STU-00001001", QrCheckInService.parseQrToken("edudesk://student/ED-STU-00001001?v=1"));

        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        LocalDate date = LocalDate.of(2026, 12, 16);

        // First QR scan records PRESENT
        QrCheckInResult first = qrCheckInService.checkInByQr(1L, date, "edudesk:ed-stu-00001001", false);
        assertEquals("Murad Həsənov", first.studentName());
        assertEquals("JAVA-2026-A", first.groupName());
        assertEquals(AttendanceStatus.PRESENT, first.status());
        assertFalse(first.alreadyCheckedIn());
        assertEquals(LocalTime.of(18, 35, 10), first.checkInTime());

        // Second scan on the same day is gracefully marked as duplicate without overwriting status
        QrCheckInResult duplicate = qrCheckInService.checkInByQr(1L, date, "ED-STU-00001001", true);
        assertTrue(duplicate.alreadyCheckedIn());
        assertEquals(AttendanceStatus.PRESENT, duplicate.status());

        // Late check-in for student #2
        QrCheckInResult lateScan = qrCheckInService.checkInByQr(1L, date, "ED-STU-00001002", true);
        assertFalse(lateScan.alreadyCheckedIn());
        assertEquals(AttendanceStatus.LATE, lateScan.status());
    }

    @Test
    void rejectsUnknownUnenrolledInactiveAndUnauthorizedCheckIns() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        LocalDate date = LocalDate.of(2026, 12, 16);

        // Unknown token
        assertThrows(IllegalArgumentException.class,
                () -> qrCheckInService.checkInByQr(1L, date, "ED-STU-99999999", false));

        // Student #3 (Tural) is enrolled in group #2, not group #1
        assertThrows(IllegalStateException.class,
                () -> qrCheckInService.checkInByQr(1L, date, "ED-STU-00001003", false));

        // Inactive (PAUSED) student cannot check in
        studentRepository.updateStatus(2L, StudentStatus.PAUSED);
        assertThrows(IllegalStateException.class,
                () -> qrCheckInService.checkInByQr(1L, date, "ED-STU-00001002", false));

        // Parent role cannot perform QR check-in
        authService.login("reshad.hasanov@mail.az", "parent123");
        assertFalse(qrCheckInService.canCheckIn());
        assertThrows(SecurityException.class,
                () -> qrCheckInService.checkInByQr(1L, date, "ED-STU-00001001", false));
    }

    @Test
    void generatesHistorySummariesAndCsvReport(@TempDir Path tempDir) throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        qrCheckInService.checkInByQr(1L, LocalDate.of(2026, 12, 16), "ED-STU-00001001", false);

        List<AttendanceHistoryEntry> history = qrCheckInService.getHistory(
                1L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), null, 100
        );
        assertEquals(3, history.size());

        List<StudentAttendanceSummary> summaries = qrCheckInService.getStudentSummaries(
                1L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)
        );
        assertEquals(2, summaries.size());

        Path csvFile = tempDir.resolve("attendance_report.csv");
        qrCheckInService.exportHistoryCsvToFile(history, csvFile);
        String content = Files.readString(csvFile, StandardCharsets.UTF_8);
        assertTrue(content.contains("Date,Group,Student,QR Token,Status,Method,Notes"));
        assertTrue(content.contains("Murad Həsənov"));
        assertTrue(content.contains("ED-STU-00001001"));
        assertTrue(content.contains(",QR,"));
    }
}
