package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;
import az.edudesk.repository.StudentRepository;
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

class StudentServiceTest {

    private AuthService authService;
    private StudentService studentService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("student_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        studentService = new StudentService(new StudentRepository(db), sessionManager);
    }

    @Test
    void adminCanListRegisterAndUpdateStudentStatus() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(studentService.canManageStudents());
        assertEquals(3, studentService.listActiveBranchStudents(null, null).size());

        Student added = studentService.registerStudent(
                "Səbinə Rəhimova", "2009-03-18", "+994551112233",
                "Günel Rəhimova", "+994551112200", 10.0, "Yeni qeydiyyat"
        );
        assertTrue(added.id() > 0);
        assertEquals(4, studentService.listActiveBranchStudents(null, StudentStatus.ACTIVE).size());

        assertTrue(studentService.changeStatus(added.id(), StudentStatus.GRADUATED));
        assertEquals(1, studentService.listActiveBranchStudents("səbinə", StudentStatus.GRADUATED).size());
    }

    @Test
    void teacherCanReadStudentsButCannotRegisterOrModify() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertFalse(studentService.canManageStudents());
        assertEquals(3, studentService.listActiveBranchStudents(null, null).size());

        assertThrows(SecurityException.class, () -> studentService.registerStudent(
                "Unauthorized", null, null, null, "+994500000000", 0.0, null
        ));
    }
}
