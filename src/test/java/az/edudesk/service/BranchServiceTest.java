package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Branch;
import az.edudesk.model.CenterType;
import az.edudesk.repository.BranchRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BranchServiceTest {

    private AuthService authService;
    private SessionManager sessionManager;
    private BranchService branchService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("branch_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        branchService = new BranchService(new BranchRepository(db), sessionManager);
    }

    @Test
    void adminCanListSwitchCreateAndUpdateBranches() throws Exception {
        authService.login("admin@edudesk.az", "admin123");

        assertEquals(2, branchService.listAccessibleBranches().size());

        Branch switched = branchService.switchActiveBranch(2L);
        assertEquals(2L, sessionManager.getActiveBranchId());
        assertEquals(CenterType.KINDERGARTEN, switched.centerType());

        Branch created = branchService.createBranch("Gəncə Filialı", CenterType.TRAINING_CENTER, "Gəncə mərkəz", "+994509998877");
        assertEquals(3, branchService.listAccessibleBranches().size());

        Branch renamed = branchService.updateBranch(created.id(), "Gəncə Mərkəzi", CenterType.COURSE, "Gəncə", "+994509998877", true);
        assertEquals("Gəncə Mərkəzi", renamed.name());
    }

    @Test
    void teacherCannotSwitchToOtherBranchesOrCreateBranches() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");

        assertEquals(1, branchService.listAccessibleBranches().size());
        assertThrows(SecurityException.class, () -> branchService.switchActiveBranch(2L));
        assertThrows(SecurityException.class, () -> branchService.createBranch("Test", CenterType.COURSE, "", ""));
    }
}
