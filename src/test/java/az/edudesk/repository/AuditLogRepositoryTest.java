package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.AuditLogEntry;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditLogRepositoryTest {

    private AuditLogRepository auditLogRepository;
    private UserRepository userRepository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("audit_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        auditLogRepository = new AuditLogRepository(db);
        userRepository = new UserRepository(db);
    }

    @Test
    void recordsAndFiltersAuditLogsAndUpdatesUsers() throws Exception {
        AuditLogEntry e1 = auditLogRepository.record(
                1L, 1L, "Nihad Məmmədov", "ADMIN",
                "BRANCH_UPDATED", "BRANCH", "1", "Updated 28 May branch address"
        );
        AuditLogEntry e2 = auditLogRepository.record(
                1L, 1L, "Nihad Məmmədov", "ADMIN",
                "USER_CREATED", "USER", "4", "Created manager@edudesk.az"
        );
        auditLogRepository.record(
                2L, 1L, "Nihad Məmmədov", "ADMIN",
                "BRANCH_UPDATED", "BRANCH", "2", "Kindergarten branch note"
        );

        assertEquals(2L, auditLogRepository.countByBranch(1L));
        List<AuditLogEntry> allBranch1 = auditLogRepository.findRecent(1L, "ALL", "", 20);
        assertEquals(2, allBranch1.size());
        assertEquals(e2.id(), allBranch1.get(0).id(), "Newest entry must appear first");
        assertEquals(e1.id(), allBranch1.get(1).id());

        List<AuditLogEntry> onlyUserCreated = auditLogRepository.findRecent(1L, "USER_CREATED", "manager", 20);
        assertEquals(1, onlyUserCreated.size());
        assertEquals("USER_CREATED", onlyUserCreated.get(0).action());

        List<User> users = userRepository.findAll();
        assertEquals(3, users.size());
        assertTrue(userRepository.updateRoleAndStatus(2L, 2L, Role.MANAGER, false));
        User updated = userRepository.findById(2L).orElseThrow();
        assertEquals(Role.MANAGER, updated.role());
        assertEquals(2L, updated.branchId());
        assertFalse(updated.active());
    }
}
