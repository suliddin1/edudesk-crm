package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import az.edudesk.ui.NavItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthServiceTest {

    private AuthService authService;
    private SessionManager sessionManager;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("auth_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
    }

    @Test
    void authenticatesSeededAdminAndPopulatesSession() throws Exception {
        Optional<User> loggedIn = authService.login("admin@edudesk.az", "admin123");

        assertTrue(loggedIn.isPresent());
        assertEquals(Role.ADMIN, loggedIn.get().role());
        assertTrue(sessionManager.isAuthenticated());
        assertTrue(sessionManager.canAccess(NavItem.SETTINGS));

        authService.logout();
        assertFalse(sessionManager.isAuthenticated());
    }

    @Test
    void rejectsWrongPasswordAndUnknownEmail() throws Exception {
        assertTrue(authService.login("admin@edudesk.az", "wrongpass").isEmpty());
        assertTrue(authService.login("nobody@edudesk.az", "admin123").isEmpty());
        assertFalse(sessionManager.isAuthenticated());
    }

    @Test
    void registersNewManagerAndBlocksDuplicateEmail() throws Exception {
        User created = authService.register(
                1L, "Kənan Rzayev", "kenan@edudesk.az", "+994501231212", "manager2026", Role.MANAGER
        );
        assertTrue(created.id() > 0);

        Optional<User> loggedIn = authService.login("KENAN@EDUDESK.AZ", "manager2026");
        assertTrue(loggedIn.isPresent());
        assertTrue(sessionManager.canAccess(NavItem.CRM));
        assertFalse(sessionManager.canAccess(NavItem.SETTINGS));

        assertThrows(IllegalStateException.class, () -> authService.register(
                1L, "Duplicate", "kenan@edudesk.az", null, "anotherPass", Role.MANAGER
        ));
    }
}
