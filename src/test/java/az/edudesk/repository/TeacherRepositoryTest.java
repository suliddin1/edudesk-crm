package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.SalaryType;
import az.edudesk.model.Teacher;
import az.edudesk.model.TeacherProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeacherRepositoryTest {

    private TeacherRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("teacher_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new TeacherRepository(db);
    }

    @Test
    void searchesByNameOrSpecializationAndFiltersBySalaryType() throws Exception {
        assertEquals(2, repository.findByBranch(1L, null, null, null).size());

        List<Teacher> bySpec = repository.findByBranch(1L, "backend", null, true);
        assertEquals(1, bySpec.size());
        assertEquals("Aynur Əliyeva", bySpec.get(0).fullName());

        List<Teacher> pctOnly = repository.findByBranch(1L, null, SalaryType.PERCENTAGE, null);
        assertEquals(1, pctOnly.size());
        assertEquals("Aynur Əliyeva", pctOnly.get(0).fullName());

        List<Teacher> fixedOnly = repository.findByBranch(1L, null, SalaryType.FIXED, null);
        assertEquals(1, fixedOnly.size());
        assertEquals("Elvin Quliyev", fixedOnly.get(0).fullName());
    }

    @Test
    void createsUpdatesAndDeactivatesTeacher() throws Exception {
        Teacher created = repository.create(new Teacher(
                0L, 1L, null, "Rəvanə Kərimli", "+994506667788",
                "revane@edudesk.az", "Python & Data Science", SalaryType.HOURLY, 35.0, true
        ));
        assertTrue(created.id() > 0);
        assertEquals(3, repository.findByBranch(1L, null, null, true).size());

        Teacher edited = new Teacher(
                created.id(), created.branchId(), null, "Rəvanə Kərimli", "+994506667788",
                "revane@edudesk.az", "Data Engineering", SalaryType.FIXED, 1600.0, true
        );
        assertTrue(repository.update(edited));
        assertEquals(SalaryType.FIXED, repository.findById(created.id()).orElseThrow().salaryType());

        assertTrue(repository.setActive(created.id(), false));
        assertEquals(2, repository.findByBranch(1L, null, null, true).size());
        assertFalse(repository.findById(created.id()).orElseThrow().active());
    }

    @Test
    void loadsAggregatedTeacherProfilesForPercentageAndFixedModels() throws Exception {
        TeacherProfile aynur = repository.loadTeacherProfile(1L).orElseThrow();
        assertEquals(List.of("JAVA-2026-A"), aynur.assignedGroups());
        assertEquals(2, aynur.activeStudentCount());
        assertEquals(2, aynur.weeklyLessonsCount());
        assertEquals(212.8, aynur.estimatedMonthlyPayAzn());

        TeacherProfile elvin = repository.loadTeacherProfile(2L).orElseThrow();
        assertEquals(List.of("IELTS-INT-03"), elvin.assignedGroups());
        assertEquals(1, elvin.activeStudentCount());
        assertEquals(1, elvin.weeklyLessonsCount());
        assertEquals(1400.0, elvin.estimatedMonthlyPayAzn());
    }
}
