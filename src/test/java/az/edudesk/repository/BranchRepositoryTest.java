package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Branch;
import az.edudesk.model.CenterType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BranchRepositoryTest {

    private BranchRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("branch_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new BranchRepository(db);
    }

    @Test
    void listsSeededBranchesAndCreatesNewCourseBranch() throws Exception {
        List<Branch> initial = repository.findAllActive();
        assertEquals(2, initial.size());

        Branch created = repository.create(new Branch(
                0L, "Sumqayıt Filialı", CenterType.COURSE, "Sumqayıt, Sülh küç. 10", "+994559001010", true
        ));
        assertTrue(created.id() > 0);
        assertEquals(3, repository.findAllActive().size());
    }

    @Test
    void updatesBranchDetailsAndDeactivatesBranch() throws Exception {
        Branch original = repository.findById(2L).orElseThrow();
        Branch updated = new Branch(
                original.id(), "Günəş Bağçası (Yenilənmiş)", CenterType.KINDERGARTEN,
                "Bakı, Yasamal", "+994502002099", false
        );

        assertTrue(repository.update(updated));
        assertEquals(1, repository.findAllActive().size());
        assertEquals("Günəş Bağçası (Yenilənmiş)", repository.findById(2L).orElseThrow().name());
    }
}
