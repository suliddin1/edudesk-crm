package az.edudesk.integration;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ExecutiveAnalyticsReport;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadActivityType;
import az.edudesk.model.LeadStage;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;
import az.edudesk.model.QrCheckInResult;
import az.edudesk.model.Student;
import az.edudesk.model.TuitionQuote;
import az.edudesk.repository.AcademicRepository;
import az.edudesk.repository.AttendanceRepository;
import az.edudesk.repository.AuditLogRepository;
import az.edudesk.repository.DebtRepository;
import az.edudesk.repository.ExamRepository;
import az.edudesk.repository.ExecutiveAnalyticsRepository;
import az.edudesk.repository.LeadActivityRepository;
import az.edudesk.repository.LeadRepository;
import az.edudesk.repository.PaymentRepository;
import az.edudesk.repository.ScheduleRepository;
import az.edudesk.repository.StudentRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import az.edudesk.service.AcademicService;
import az.edudesk.service.AuditAndAdminService;
import az.edudesk.service.AuthService;
import az.edudesk.service.CrmConversionService;
import az.edudesk.service.DebtService;
import az.edudesk.service.ExamService;
import az.edudesk.service.ExecutiveAnalyticsService;
import az.edudesk.service.LeadService;
import az.edudesk.service.PaymentService;
import az.edudesk.service.QrCheckInService;
import az.edudesk.service.ScheduleConflictException;
import az.edudesk.service.ScheduleService;
import az.edudesk.service.StudentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Full cross-module End-to-End Integration Test exercising the EduDesk CRM lifecycle
 * on a real SQLite database: Auth -> CRM Lead -> 1-Click Conversion -> Schedule Conflict Guard
 * -> QR Check-In -> AZN Payment & Debt Clearance -> Exam Grading -> Executive Analytics & Audit Export.
 */
class EndToEndAcademicLifecycleTest {

    @Test
    void executesCompleteEducationCentreLifecycleEndToEnd(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("e2e_lifecycle.db"));
        assertEquals(5, new MigrationRunner(db).migrate());
        assertTrue(new DatabaseSeeder(db).seedIfEmpty());

        SessionManager session = new SessionManager();
        UserRepository userRepo = new UserRepository(db);
        StudentRepository studentRepo = new StudentRepository(db);
        AcademicRepository academicRepo = new AcademicRepository(db);
        AttendanceRepository attendanceRepo = new AttendanceRepository(db);
        LeadRepository leadRepo = new LeadRepository(db);

        AuthService authService = new AuthService(userRepo, session);
        StudentService studentService = new StudentService(studentRepo, session);
        AcademicService academicService = new AcademicService(academicRepo, session);
        ScheduleService scheduleService = new ScheduleService(new ScheduleRepository(db), session);
        QrCheckInService qrCheckInService = new QrCheckInService(attendanceRepo, studentRepo, session);
        PaymentService paymentService = new PaymentService(new PaymentRepository(db), studentRepo, session);
        DebtService debtService = new DebtService(new DebtRepository(db), session);
        ExamService examService = new ExamService(new ExamRepository(db), session);
        LeadService leadService = new LeadService(leadRepo, session);
        CrmConversionService crmConversionService = new CrmConversionService(
                leadRepo, new LeadActivityRepository(db), studentService, academicService, session
        );
        ExecutiveAnalyticsService executiveAnalyticsService = new ExecutiveAnalyticsService(
                new ExecutiveAnalyticsRepository(db), session
        );
        AuditAndAdminService auditService = new AuditAndAdminService(new AuditLogRepository(db), userRepo, session);

        // 1. Admin login
        authService.login("admin@edudesk.az", "admin123");

        // 2. CRM Lead capture -> call logged -> 1-click conversion into Student enrolled in JAVA-2026-A (#1)
        Lead lead = leadService.createLead(
                "Orxan Məmmədli", "+994506667788", "INSTAGRAM", "Java Backend",
                LocalDate.of(2026, 12, 25), "Qış qrupuna yazılmaq istəyir"
        );
        crmConversionService.logActivity(lead.id(), LeadActivityType.CALL, "Qiymət və dərs cədvəli razılaşdırıldı", null);
        CrmConversionService.ConversionResult converted = crmConversionService.convertLeadToStudent(
                lead.id(), "Ramin Məmmədli", "+994506667700", 10.0, 1L
        );
        assertEquals(LeadStage.ENROLLED, converted.convertedLead().stage());
        Student newStudent = converted.createdStudent();
        assertTrue(newStudent.qrToken().startsWith("ED-STU-"));

        // 3. Schedule conflict guard: overlapping room 101 & teacher 1 slot on Monday 19:00-20:00 must fail
        assertThrows(ScheduleConflictException.class, () -> scheduleService.createSlot(
                2L, 1L, 1L, 1, LocalTime.of(19, 0), LocalTime.of(20, 0)
        ));

        // 4. QR badge fast check-in for newly enrolled student
        QrCheckInResult checkIn = qrCheckInService.checkInByQr(
                1L, LocalDate.of(2026, 12, 24), "EDUDESK:" + newStudent.qrToken(), false
        );
        assertFalse(checkIn.alreadyCheckedIn());
        assertEquals(newStudent.id(), checkIn.studentId());

        // 5. Tuition quote (280 AZN - 10% = 252 AZN), AZN payment & debt clearance
        YearMonth dec2026 = YearMonth.of(2026, 12);
        TuitionQuote quote = paymentService.calculateTuitionQuote(newStudent.id(), 1L, dec2026).orElseThrow();
        assertEquals(252.0, quote.remainingDueAzn());

        PaymentEntry payment = paymentService.recordPayment(
                newStudent.id(), 1L, 252.0, PaymentMethod.CARD, dec2026, "Dekabr ödənişi"
        );
        assertTrue(payment.receiptNo().startsWith("ED-RCP-202612-"));
        assertTrue(debtService.listMonthlyBalances(dec2026, true, false, newStudent.fullName()).isEmpty(),
                "Student should have zero debt after full payment");

        // 6. Exam grading for the new student (96 / 100 on seeded Exam #1)
        ExamService.GradeSaveResult gradeResult = examService.saveGrades(
                1L, Map.of(newStudent.id(), 96.0), Map.of(newStudent.id(), "Əla başlanğıc"), true
        );
        assertEquals(1, gradeResult.savedCount());
        assertEquals(1, gradeResult.notificationsQueued());

        // 7. Executive analytics reflects increased revenue (532 + 252 = 784 AZN), CRM conversion (1/3 = 33.3%) & exports
        ExecutiveAnalyticsReport execReport = executiveAnalyticsService.loadCurrentBranchReport("2026-12");
        assertEquals(4, execReport.activeStudents());
        assertEquals(784.0, execReport.monthlyRevenueAzn());
        assertEquals(39.0, execReport.netProfitAzn(), "784 AZN revenue - 745 AZN expenses = +39 AZN net profit");
        assertEquals(3, execReport.totalLeads());
        assertEquals(1, execReport.enrolledLeads());
        assertEquals(33.3, execReport.crmConversionPct());

        Path htmlOut = executiveAnalyticsService.exportPrintableHtml("2026-12", tempDir.resolve("e2e_report.html"));
        assertTrue(Files.exists(htmlOut));
        assertTrue(Files.readString(htmlOut).contains("784.00 AZN"));

        // 8. Operational audit log records lifecycle completion
        auditService.logAction("E2E_VERIFIED", "SYSTEM", "1", "Completed full academic lifecycle check");
        assertFalse(auditService.listAuditLogs("E2E_VERIFIED", "", 10).isEmpty());
    }
}
