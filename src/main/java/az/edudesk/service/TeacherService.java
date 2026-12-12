package az.edudesk.service;

import az.edudesk.model.Role;
import az.edudesk.model.SalaryType;
import az.edudesk.model.Teacher;
import az.edudesk.model.TeacherProfile;
import az.edudesk.model.User;
import az.edudesk.repository.TeacherRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Branch-scoped business service for managing teachers and payroll rate configurations
 * with RBAC write protection.
 */
public final class TeacherService {

    private final TeacherRepository teacherRepository;
    private final SessionManager sessionManager;

    public TeacherService(TeacherRepository teacherRepository, SessionManager sessionManager) {
        this.teacherRepository = Objects.requireNonNull(teacherRepository, "teacherRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public List<Teacher> listActiveBranchTeachers(
            String searchQuery,
            SalaryType salaryTypeFilter,
            Boolean activeOnly
    ) throws SQLException {
        return teacherRepository.findByBranch(
                sessionManager.getActiveBranchId(),
                searchQuery,
                salaryTypeFilter,
                activeOnly
        );
    }

    public Optional<TeacherProfile> getTeacherProfile(long teacherId) throws SQLException {
        return teacherRepository.loadTeacherProfile(teacherId);
    }

    public boolean canManageTeachers() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public Teacher registerTeacher(
            String fullName,
            String phone,
            String email,
            String specialization,
            SalaryType salaryType,
            double salaryRate
    ) throws SQLException {
        requireWritePermission();
        long branchId = sessionManager.getActiveBranchId();
        Teacher teacher = new Teacher(
                0L,
                branchId,
                null,
                fullName,
                phone,
                normalizeOptional(email),
                normalizeOptional(specialization),
                salaryType,
                salaryRate,
                true
        );
        return teacherRepository.create(teacher);
    }

    public Teacher updateSalaryConfig(long teacherId, SalaryType salaryType, double salaryRate) throws SQLException {
        requireWritePermission();
        Teacher existing = teacherRepository.findById(teacherId)
                .orElseThrow(() -> new IllegalArgumentException("Teacher not found: " + teacherId));

        Teacher updated = new Teacher(
                existing.id(),
                existing.branchId(),
                existing.userId(),
                existing.fullName(),
                existing.phone(),
                existing.email(),
                existing.specialization(),
                salaryType,
                salaryRate,
                existing.active()
        );
        teacherRepository.update(updated);
        return updated;
    }

    public boolean updateTeacher(Teacher teacher) throws SQLException {
        requireWritePermission();
        return teacherRepository.update(teacher);
    }

    public boolean setTeacherActive(long teacherId, boolean active) throws SQLException {
        requireWritePermission();
        return teacherRepository.setActive(teacherId, active);
    }

    private void requireWritePermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can modify teacher records");
        }
    }

    private String normalizeOptional(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
