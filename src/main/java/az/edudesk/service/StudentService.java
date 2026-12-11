package az.edudesk.service;

import az.edudesk.model.Role;
import az.edudesk.model.Student;
import az.edudesk.model.StudentProfile;
import az.edudesk.model.StudentStatus;
import az.edudesk.model.User;
import az.edudesk.repository.StudentRepository;
import az.edudesk.security.SessionManager;
import az.edudesk.util.QrCodeGenerator;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Branch-scoped business service for managing students with RBAC write protection.
 */
public final class StudentService {

    private final StudentRepository studentRepository;
    private final SessionManager sessionManager;

    public StudentService(StudentRepository studentRepository, SessionManager sessionManager) {
        this.studentRepository = Objects.requireNonNull(studentRepository, "studentRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public List<Student> listActiveBranchStudents(String searchQuery, StudentStatus statusFilter) throws SQLException {
        return studentRepository.findByBranch(sessionManager.getActiveBranchId(), searchQuery, statusFilter);
    }

    public Optional<Student> findByQrToken(String qrToken) throws SQLException {
        return studentRepository.findByQrToken(qrToken);
    }

    public Optional<StudentProfile> getStudentProfile(long studentId) throws SQLException {
        return studentRepository.loadStudentProfile(studentId);
    }

    public Path exportStudentQrBadge(long studentId, Path targetFile) throws SQLException, IOException {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("Student not found: " + studentId));
        return QrCodeGenerator.savePng(student.qrToken(), 300, targetFile);
    }

    public boolean canManageStudents() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public Student registerStudent(
            String fullName,
            String birthDate,
            String phone,
            String parentName,
            String parentPhone,
            double monthlyDiscountPct,
            String notes
    ) throws SQLException {
        requireWritePermission();
        long branchId = sessionManager.getActiveBranchId();
        Student student = new Student(
                0L,
                branchId,
                null,
                fullName,
                normalizeOptional(birthDate),
                normalizeOptional(phone),
                normalizeOptional(parentName),
                parentPhone,
                Student.generateQrToken(),
                StudentStatus.ACTIVE,
                monthlyDiscountPct,
                normalizeOptional(notes)
        );
        return studentRepository.create(student);
    }

    public boolean changeStatus(long studentId, StudentStatus newStatus) throws SQLException {
        requireWritePermission();
        return studentRepository.updateStatus(studentId, newStatus);
    }

    public boolean updateStudent(Student student) throws SQLException {
        requireWritePermission();
        return studentRepository.update(student);
    }

    private void requireWritePermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can modify student records");
        }
    }

    private String normalizeOptional(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
