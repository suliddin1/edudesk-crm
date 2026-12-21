package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadActivity;
import az.edudesk.model.LeadActivityType;
import az.edudesk.model.LeadSourceStat;
import az.edudesk.model.LeadStage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeadActivityRepositoryTest {

    private LeadRepository leadRepository;
    private LeadActivityRepository activityRepository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("lead_act_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        leadRepository = new LeadRepository(db);
        activityRepository = new LeadActivityRepository(db);
    }

    @Test
    void logsActivitiesFindsDueCallbacksAndSummarizesSources() throws Exception {
        LeadActivity call = activityRepository.recordActivity(
                1L, LeadActivityType.CALL, "Sınaq dərsi vaxtı təsdiqləndi", 1L
        );
        assertTrue(call.id() > 0);
        assertEquals("Nihad Məmmədov", call.createdByName());
        assertEquals(1, activityRepository.findByLead(1L).size());

        // Both seeded leads have next_follow_up = 2026-12-08
        List<Lead> due = activityRepository.findDueFollowUps(1L, "2026-12-20");
        assertEquals(2, due.size());

        leadRepository.updateStage(1L, 1L, LeadStage.ENROLLED);
        assertEquals(1, activityRepository.findDueFollowUps(1L, "2026-12-20").size());

        List<LeadSourceStat> sources = activityRepository.summarizeBySource(1L);
        assertEquals(2, sources.size());
        LeadSourceStat ig = sources.stream().filter(s -> s.source().equals("INSTAGRAM")).findFirst().orElseThrow();
        assertEquals(100.0, ig.conversionRatePct());
    }
}
