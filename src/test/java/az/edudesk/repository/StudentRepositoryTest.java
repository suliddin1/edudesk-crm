package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StudentRepositoryTest {

    private StudentRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("student_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new StudentRepository(db);
    }

    @Test
    void searchesByNameAndQrTokenAndFiltersByStatus() throws Exception {
        List<Student> all = repository.findByBranch(1L, null, null);
        assertEquals(3, all.size());

        List<Student> byName = repository.findByBranch(1L, "murad", StudentStatus.ACTIVE);
        assertEquals(1, byName.size());
        assertEquals("Murad Həsənov", byName.get(0).fullName());

        Student byQr = repository.findByQrToken("ed-stu-00001002").orElseThrow();
        assertEquals("Ləman İsmayılova", byQr.fullName());
    }

    @Test
    void createsUpdatesAndChangesStudentStatus() throws Exception {
        Student created = repository.create(new Student(
                0L, 1L, null, "Orxan Vəliyev", "2008-11-05", "+994509001122",
                "Səid Vəliyev", "+994509001100", "", StudentStatus.ACTIVE, 15.0, "Olimpiada qrupu"
        ));
        assertTrue(created.id() > 0);
        assertTrue(created.qrToken().startsWith("ED-STU-"));

        assertTrue(repository.updateStatus(created.id(), StudentStatus.PAUSED));
        assertEquals(1, repository.findByBranch(1L, null, StudentStatus.PAUSED).size());

        Student edited = new Student(
                created.id(), created.branchId(), null, "Orxan Vəliyev (Yenilənmiş)",
                created.birthDate(), created.phone(), created.parentName(), created.parentPhone(),
                created.qrToken(), StudentStatus.ACTIVE, 20.0, "Güzəşt artırıldı"
        );
        assertTrue(repository.update(edited));
        assertEquals(20.0, repository.findById(created.id()).orElseThrow().monthlyDiscountPct());
    }

    @Test
    void loadsAggregatedStudentProfileWithGroupsPaymentsAttendanceAndExams() throws Exception {
        az.edudesk.model.StudentProfile profile = repository.loadStudentProfile(1L).orElseThrow();

        assertEquals("Murad Həsənov", profile.student().fullName());
        assertEquals(List.of("JAVA-2026-A"), profile.enrolledGroups());
        assertEquals(252.0, profile.totalPaidAzn());
        assertEquals(1, profile.attendedLessons());
        assertEquals(1, profile.totalLessons());
        assertEquals(100.0, profile.attendanceRatePct());
        assertEquals(92.0, profile.averageExamPct());
    }
}
