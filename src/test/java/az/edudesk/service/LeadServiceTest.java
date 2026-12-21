package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadStage;
import az.edudesk.repository.LeadRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeadServiceTest {

    private AuthService authService;
    private LeadService leadService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("lead_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        leadService = new LeadService(new LeadRepository(db), sessionManager);
    }

    @Test
    void adminCreatesLeadMovesAcrossKanbanStagesAndChecksConversionStats() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(leadService.canManageLeads());

        Lead created = leadService.createLead(
                "Aysel Qasımova", "+994507778899", "REFERRAL", "Frontend React",
                LocalDate.of(2026, 12, 23), "Dostu tövsiyə edib"
        );
        assertEquals(LeadStage.NEW, created.stage());

        assertTrue(leadService.moveToStage(created.id(), LeadStage.ENROLLED));

        Map<LeadStage, List<Lead>> board = leadService.getKanbanColumns(null, null);
        assertEquals(1, board.get(LeadStage.NEW).size());
        assertEquals(1, board.get(LeadStage.TRIAL_SCHEDULED).size());
        assertEquals(1, board.get(LeadStage.ENROLLED).size());

        LeadService.PipelineStats stats = leadService.getPipelineStats();
        assertEquals(3, stats.totalLeads());
        assertEquals(2, stats.activeLeads());
        assertEquals(1, stats.enrolledCount());
        assertEquals(33.3, stats.conversionRatePct());
    }

    @Test
    void forbidsTeacherFromMutatingCrmLeads() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertFalse(leadService.canManageLeads());
        assertThrows(SecurityException.class, () -> leadService.createLead(
                "Unauthorized Lead", "+994501112233", "INSTAGRAM", "Java", null, ""
        ));
    }
}
