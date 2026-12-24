package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.AuditLogEntry;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.AuditLogRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditAndAdminServiceTest {

    private AuthService authService;
    private AuditAndAdminService adminService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("audit_admin_service_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        UserRepository userRepository = new UserRepository(db);
        authService = new AuthService(userRepository, sessionManager);
        adminService = new AuditAndAdminService(new AuditLogRepository(db), userRepository, sessionManager);
    }

    @Test
    void createsUsersUpdatesPermissionsRecordsAuditTrailAndExportsCsv(@TempDir Path tempDir) throws Exception {
        authService.login("admin@edudesk.az", "admin123");

        User created = adminService.createUser(
                1L, "Leyla Qasımova", "leyla.manager@edudesk.az", "+994501234567", "manager123", Role.MANAGER
        );
        assertEquals(Role.MANAGER, created.role());
        assertTrue(created.active());

        // Self-demotion or self-deactivation must be blocked
        assertThrows(IllegalStateException.class, () -> adminService.updateUserPermissions(1L, 1L, Role.TEACHER, true));
        assertThrows(IllegalStateException.class, () -> adminService.updateUserPermissions(1L, 1L, Role.ADMIN, false));

        User updated = adminService.updateUserPermissions(created.id(), 2L, Role.TEACHER, false);
        assertEquals(Role.TEACHER, updated.role());
        assertEquals(2L, updated.branchId());
        assertFalse(updated.active());

        List<AuditLogEntry> logs = adminService.listAuditLogs("ALL", "", 20);
        assertEquals(2, logs.size());
        assertEquals("USER_PERMISSIONS_UPDATED", logs.get(0).action());
        assertEquals("USER_CREATED", logs.get(1).action());

        Path csvPath = adminService.exportAuditCsv("ALL", "", tempDir.resolve("audit_logs.csv"));
        String csv = Files.readString(csvPath, StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF"));
        assertTrue(csv.contains("USER_CREATED"));
        assertTrue(csv.contains("leyla.manager@edudesk.az"));
    }

    @Test
    void enforcesAdminRbacForUserAdminAndAuditLogs() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertThrows(SecurityException.class, () -> adminService.listAllUsers());
        assertThrows(SecurityException.class, () -> adminService.listAuditLogs("ALL", "", 10));
        assertThrows(SecurityException.class, () -> adminService.createUser(
                1L, "Test", "t@edudesk.az", "", "secret123", Role.PARENT
        ));
    }
}
