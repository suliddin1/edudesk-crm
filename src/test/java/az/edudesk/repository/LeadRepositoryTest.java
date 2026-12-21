package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadStage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LeadRepositoryTest {

    private LeadRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("lead_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new LeadRepository(db);
    }

    @Test
    void queriesSeededLeadsFiltersByStageAndSourceAndCountsPipeline() throws Exception {
        List<Lead> all = repository.findByBranch(1L, null, null, null);
        assertEquals(2, all.size());

        List<Lead> igOnly = repository.findByBranch(1L, LeadStage.TRIAL_SCHEDULED, "INSTAGRAM", "Fərid");
        assertEquals(1, igOnly.size());
        assertEquals("Fərid Kərimov", igOnly.get(0).fullName());

        Map<LeadStage, Integer> counts = repository.countByStage(1L);
        assertEquals(1, counts.get(LeadStage.NEW));
        assertEquals(1, counts.get(LeadStage.TRIAL_SCHEDULED));
        assertEquals(0, counts.get(LeadStage.ENROLLED));
    }

    @Test
    void createsMovesStageUpdatesFollowUpAndDeletesLead() throws Exception {
        Lead created = repository.create(new Lead(
                0L, 1L, "Orxan Vəliyev", "+994506667788", "WEBSITE",
                "Python Data Science", LeadStage.NEW, 1L, "2026-12-22", "Axşam qrupu maraqlanır"
        ));
        assertTrue(created.id() > 0);

        assertTrue(repository.updateStage(created.id(), 1L, LeadStage.CONTACTED));
        assertTrue(repository.updateFollowUpAndNotes(created.id(), 1L, "2026-12-24", "Sınaq dərsinə razılaşdı"));

        Lead reloaded = repository.findById(created.id()).orElseThrow();
        assertEquals(LeadStage.CONTACTED, reloaded.stage());
        assertEquals("2026-12-24", reloaded.nextFollowUp());

        assertTrue(repository.delete(created.id(), 1L));
        assertTrue(repository.findById(created.id()).isEmpty());
    }
}
