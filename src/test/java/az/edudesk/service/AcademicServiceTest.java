package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Room;
import az.edudesk.model.StudyGroup;
import az.edudesk.model.Subject;
import az.edudesk.repository.AcademicRepository;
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

class AcademicServiceTest {

    private AuthService authService;
    private AcademicService academicService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("academic_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        academicService = new AcademicService(new AcademicRepository(db), sessionManager);
    }

    @Test
    void enforcesRoomCapacityAndGroupSeatLimitDuringEnrollment() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(academicService.canManageAcademics());

        Subject math = academicService.createSubject("SAT Riyaziyyat", "Abituriyent & SAT", 200.0);
        Room smallRoom = academicService.createRoom("Kiçik Otaq 1", 2, "1-ci mərtəbə");

        // Group capacity cannot exceed assigned room capacity
        assertThrows(IllegalArgumentException.class, () -> academicService.createGroup(
                "SAT-FULL", math.id(), 1L, smallRoom.id(), 5, 200.0, "2026-12-15"
        ));

        StudyGroup satGroup = academicService.createGroup(
                "SAT-2026-A", math.id(), 1L, smallRoom.id(), 2, 200.0, "2026-12-15"
        );

        academicService.enrollStudent(satGroup.id(), 1L);
        // Duplicate enrollment must be rejected
        assertThrows(IllegalStateException.class, () -> academicService.enrollStudent(satGroup.id(), 1L));

        academicService.enrollStudent(satGroup.id(), 2L);
        assertEquals(2, academicService.listEnrolledStudents(satGroup.id()).size());

        // Third student must be blocked because capacity is 2/2
        assertThrows(IllegalStateException.class, () -> academicService.enrollStudent(satGroup.id(), 3L));

        // After removing one student, enrolling student #3 succeeds
        assertTrue(academicService.removeStudentFromGroup(satGroup.id(), 2L));
        academicService.enrollStudent(satGroup.id(), 3L);
        assertEquals(2, academicService.listEnrolledStudents(satGroup.id()).size());
    }

    @Test
    void teacherCanReadGroupsButCannotModifyOrEnroll() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertFalse(academicService.canManageAcademics());
        assertEquals(2, academicService.listGroupSummaries(null, true).size());

        assertThrows(SecurityException.class, () -> academicService.createSubject("Forbidden", "", 100.0));
        assertThrows(SecurityException.class, () -> academicService.createRoom("Forbidden", 10, "1"));
        assertThrows(SecurityException.class, () -> academicService.enrollStudent(1L, 3L));
    }
}
