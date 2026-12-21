package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadActivity;
import az.edudesk.model.LeadActivityType;
import az.edudesk.model.LeadSourceStat;
import az.edudesk.model.LeadStage;
import az.edudesk.repository.AcademicRepository;
import az.edudesk.repository.LeadActivityRepository;
import az.edudesk.repository.LeadRepository;
import az.edudesk.repository.StudentRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrmConversionServiceTest {

    private AuthService authService;
    private AcademicService academicService;
    private CrmConversionService conversionService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("crm_conv_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        StudentService studentService = new StudentService(new StudentRepository(db), sessionManager);
        academicService = new AcademicService(new AcademicRepository(db), sessionManager);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-21T08:00:00Z"), ZoneOffset.UTC);

        conversionService = new CrmConversionService(
                new LeadRepository(db),
                new LeadActivityRepository(db),
                studentService,
                academicService,
                sessionManager,
                fixedClock
        );
    }

    @Test
    void logsCallAdvancesStageTracksCallbacksAndConvertsLeadToEnrolledStudent() throws Exception {
        authService.login("admin@edudesk.az", "admin123");

        // Lead #2 (Nərmin Cəfərova, NEW, follow-up 2026-12-08)
        List<Lead> due = conversionService.getDueFollowUps();
        assertEquals(2, due.size());

        LeadActivity call = conversionService.logActivity(
                2L, LeadActivityType.CALL, "IELTS qrupuna yazılmaq istəyir", LocalDate.of(2026, 12, 25)
        );
        assertEquals(LeadActivityType.CALL, call.type());

        // Convert Lead #2 into real Student and enroll into IELTS group (#2)
        CrmConversionService.ConversionResult res = conversionService.convertLeadToStudent(
                2L, "Elçin Cəfərov", "+994558009900", 5.0, 2L
        );
        assertEquals(LeadStage.ENROLLED, res.convertedLead().stage());
        assertNotNull(res.createdStudent().qrToken());
        assertTrue(res.createdStudent().qrToken().startsWith("ED-STU-"));
        assertEquals(2L, res.enrolledGroupId());

        // Verify student is enrolled in IELTS group #2
        assertTrue(academicService.listEnrolledStudents(2L).stream()
                .anyMatch(s -> s.id() == res.createdStudent().id()));

        // Duplicate conversion is rejected
        assertThrows(IllegalStateException.class, () -> conversionService.convertLeadToStudent(
                2L, "Elçin Cəfərov", "+994558009900", 0.0, null
        ));

        // Source analytics reflects 100% WhatsApp conversion (1/1)
        List<LeadSourceStat> stats = conversionService.getSourceAnalytics();
        LeadSourceStat wa = stats.stream().filter(s -> s.source().equals("WHATSAPP")).findFirst().orElseThrow();
        assertEquals(100.0, wa.conversionRatePct());
    }

    @Test
    void forbidsTeacherFromConvertingLeads() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertThrows(SecurityException.class, () -> conversionService.convertLeadToStudent(
                1L, "Parent", "+994501112233", 0.0, 1L
        ));
    }
}
