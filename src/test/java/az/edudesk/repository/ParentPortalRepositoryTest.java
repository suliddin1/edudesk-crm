package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.ChildAttendanceDay;
import az.edudesk.model.ChildLessonSlot;
import az.edudesk.model.ChildSummary;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParentPortalRepositoryTest {

    private ParentPortalRepository portalRepository;
    private StudentRepository studentRepository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("parent_portal_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        portalRepository = new ParentPortalRepository(db);
        studentRepository = new StudentRepository(db);
    }

    @Test
    void findsParentChildrenIncludingSiblingsLoadsAttendanceAndWeeklySchedule() throws Exception {
        // Parent Rəşad Həsənov (+994505003344) initially has 1 child: Murad Həsənov
        List<ChildSummary> initial = portalRepository.findChildrenByParentPhone(1L, "050 500 33 44");
        assertEquals(1, initial.size());
        ChildSummary murad = initial.get(0);
        assertEquals("Murad Həsənov", murad.student().fullName());
        assertEquals(List.of("JAVA-2026-A"), murad.enrolledGroups());
        assertEquals(2, murad.weeklyLessonCount());

        // Add sibling under the same parent phone -> multi-child selector picks up both
        studentRepository.create(new Student(
                0L, 1L, null, "Aylin Həsənova", "2011-05-12", null,
                "Rəşad Həsənov", "+994505003344", "ED-STU-00001099", StudentStatus.ACTIVE, 10.0, null
        ));
        assertEquals(2, portalRepository.findChildrenByParentPhone(1L, "+994505003344").size());

        // Monthly attendance calendar for Murad in 2026-12
        List<ChildAttendanceDay> dec = portalRepository.findChildAttendanceForMonth(1L, YearMonth.of(2026, 12));
        assertEquals(1, dec.size());
        assertEquals(LocalDate.of(2026, 12, 1), dec.get(0).lessonDate());
        assertEquals(AttendanceStatus.PRESENT, dec.get(0).status());
        assertTrue(dec.get(0).viaQr());

        // Weekly timetable for Murad (Mon & Wed 18:30-20:30 JAVA-2026-A)
        List<ChildLessonSlot> schedule = portalRepository.findChildWeeklySchedule(1L);
        assertEquals(2, schedule.size());
        assertEquals(1, schedule.get(0).dayOfWeek());
        assertEquals(3, schedule.get(1).dayOfWeek());
        assertEquals("Aynur Əliyeva", schedule.get(0).teacherName());
    }
}
