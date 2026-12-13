package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.Room;
import az.edudesk.model.StudyGroup;
import az.edudesk.model.Subject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AcademicRepositoryTest {

    private AcademicRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("academic_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new AcademicRepository(db);
    }

    @Test
    void loadsSeededSubjectsRoomsAndGroupSummaries() throws Exception {
        assertEquals(2, repository.findSubjectsByBranch(1L).size());
        assertEquals(2, repository.findRoomsByBranch(1L, true).size());

        List<GroupSummary> groups = repository.findGroupSummariesByBranch(1L, null, true);
        assertEquals(2, groups.size());

        List<GroupSummary> javaOnly = repository.findGroupSummariesByBranch(1L, "java", true);
        assertEquals(1, javaOnly.size());
        assertEquals("JAVA-2026-A", javaOnly.get(0).group().name());
        assertEquals(2, javaOnly.get(0).enrolledCount());
        assertEquals(12, javaOnly.get(0).remainingSeats());
    }

    @Test
    void createsSubjectRoomGroupAndManagesStudentEnrollmentLifecycle() throws Exception {
        Subject uiux = repository.createSubject(new Subject(0L, 1L, "UI/UX Dizayn", "Figma & Prototyping", 220.0));
        Room studio = repository.createRoom(new Room(0L, 1L, "Otaq 303 (Design Studio)", 8, "3-cü mərtəbə", true));
        StudyGroup group = repository.createGroup(new StudyGroup(
                0L, 1L, "UIUX-2026-01", uiux.id(), 1L, studio.id(), 8, 220.0, "2026-12-15", true
        ));

        assertTrue(group.id() > 0);
        assertEquals(0, repository.countActiveEnrollments(group.id()));

        repository.enrollStudent(group.id(), 1L);
        assertTrue(repository.isStudentEnrolled(group.id(), 1L));
        assertEquals(1, repository.findEnrolledStudents(group.id()).size());

        assertTrue(repository.removeStudentFromGroup(group.id(), 1L));
        assertFalse(repository.isStudentEnrolled(group.id(), 1L));
        assertEquals(0, repository.countActiveEnrollments(group.id()));

        // Re-enrolling same student reactivates existing enrollment row cleanly
        repository.enrollStudent(group.id(), 1L);
        assertEquals(1, repository.countActiveEnrollments(group.id()));
    }
}
