package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.SalaryType;
import az.edudesk.model.Teacher;
import az.edudesk.model.TeacherProfile;
import az.edudesk.repository.TeacherRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeacherServiceTest {

    private AuthService authService;
    private TeacherService teacherService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("teacher_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        teacherService = new TeacherService(new TeacherRepository(db), sessionManager);
    }

    @Test
    void adminCanRegisterUpdateSalaryConfigToggleStatusAndLoadProfile() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(teacherService.canManageTeachers());
        assertEquals(2, teacherService.listActiveBranchTeachers(null, null, true).size());

        Teacher created = teacherService.registerTeacher(
                "Zaur Abbasov", "+994503334455", "zaur@edudesk.az",
                "Frontend & React", SalaryType.HOURLY, 30.0
        );
        assertTrue(created.id() > 0);
        assertEquals(3, teacherService.listActiveBranchTeachers(null, null, true).size());
        assertEquals(240.0, created.estimateMonthlyPay(2, 0.0));

        Teacher updated = teacherService.updateSalaryConfig(created.id(), SalaryType.PERCENTAGE, 45.0);
        assertEquals(SalaryType.PERCENTAGE, updated.salaryType());
        assertEquals(45.0, updated.salaryRate());

        assertTrue(teacherService.setTeacherActive(created.id(), false));
        assertEquals(2, teacherService.listActiveBranchTeachers(null, null, true).size());

        TeacherProfile aynur = teacherService.getTeacherProfile(1L).orElseThrow();
        assertEquals(212.8, aynur.estimatedMonthlyPayAzn());
    }

    @Test
    void rejectsPercentageOver100() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertThrows(IllegalArgumentException.class, () -> teacherService.registerTeacher(
                "Invalid", "+994501112233", null, null, SalaryType.PERCENTAGE, 125.0
        ));
        assertThrows(IllegalArgumentException.class, () -> teacherService.updateSalaryConfig(
                1L, SalaryType.PERCENTAGE, 101.0
        ));
    }

    @Test
    void teacherRoleCannotModifyTeachersOrSalaryConfig() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertFalse(teacherService.canManageTeachers());
        assertEquals(2, teacherService.listActiveBranchTeachers(null, null, true).size());

        assertThrows(SecurityException.class, () -> teacherService.registerTeacher(
                "Unauthorized", "+994500000000", null, null, SalaryType.FIXED, 1000.0
        ));
        assertThrows(SecurityException.class, () -> teacherService.updateSalaryConfig(
                1L, SalaryType.FIXED, 5000.0
        ));
        assertThrows(SecurityException.class, () -> teacherService.setTeacherActive(2L, false));
    }
}
