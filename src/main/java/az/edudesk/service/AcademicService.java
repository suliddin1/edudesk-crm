package az.edudesk.service;

import az.edudesk.model.GroupSummary;
import az.edudesk.model.Role;
import az.edudesk.model.Room;
import az.edudesk.model.Student;
import az.edudesk.model.StudyGroup;
import az.edudesk.model.Subject;
import az.edudesk.model.User;
import az.edudesk.repository.AcademicRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/**
 * Branch-scoped service for managing subjects, classrooms, study groups,
 * and student enrollments with RBAC and capacity enforcement.
 */
public final class AcademicService {

    private final AcademicRepository academicRepository;
    private final SessionManager sessionManager;

    public AcademicService(AcademicRepository academicRepository, SessionManager sessionManager) {
        this.academicRepository = Objects.requireNonNull(academicRepository, "academicRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public boolean canManageAcademics() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    // ---- Subjects ----

    public List<Subject> listSubjects() throws SQLException {
        return academicRepository.findSubjectsByBranch(sessionManager.getActiveBranchId());
    }

    public Subject createSubject(String name, String description, double monthlyFeeAzn) throws SQLException {
        requireWritePermission();
        Subject subject = new Subject(0L, sessionManager.getActiveBranchId(), name, normalize(description), monthlyFeeAzn);
        return academicRepository.createSubject(subject);
    }

    // ---- Rooms ----

    public List<Room> listRooms(boolean activeOnly) throws SQLException {
        return academicRepository.findRoomsByBranch(sessionManager.getActiveBranchId(), activeOnly);
    }

    public Room createRoom(String name, int capacity, String floor) throws SQLException {
        requireWritePermission();
        Room room = new Room(0L, sessionManager.getActiveBranchId(), name, capacity, normalize(floor), true);
        return academicRepository.createRoom(room);
    }

    public boolean setRoomActive(long roomId, boolean active) throws SQLException {
        requireWritePermission();
        return academicRepository.setRoomActive(roomId, active);
    }

    // ---- Study Groups ----

    public List<GroupSummary> listGroupSummaries(String searchQuery, boolean activeOnly) throws SQLException {
        return academicRepository.findGroupSummariesByBranch(sessionManager.getActiveBranchId(), searchQuery, activeOnly);
    }

    public StudyGroup createGroup(
            String name,
            long subjectId,
            Long teacherId,
            Long roomId,
            int maxCapacity,
            double monthlyFeeAzn,
            String startDate
    ) throws SQLException {
        requireWritePermission();
        if (roomId != null) {
            Room room = academicRepository.findRoomById(roomId)
                    .orElseThrow(() -> new IllegalArgumentException("Room not found: " + roomId));
            if (maxCapacity > room.capacity()) {
                throw new IllegalArgumentException(
                        "Group capacity (" + maxCapacity + ") exceeds room capacity (" + room.capacity() + ")"
                );
            }
        }
        StudyGroup group = new StudyGroup(
                0L,
                sessionManager.getActiveBranchId(),
                name,
                subjectId,
                teacherId,
                roomId,
                maxCapacity,
                monthlyFeeAzn,
                normalize(startDate),
                true
        );
        return academicRepository.createGroup(group);
    }

    // ---- Enrollments ----

    public List<Student> listEnrolledStudents(long groupId) throws SQLException {
        return academicRepository.findEnrolledStudents(groupId);
    }

    public void enrollStudent(long groupId, long studentId) throws SQLException {
        requireWritePermission();
        StudyGroup group = academicRepository.findGroupById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Study group not found: " + groupId));
        if (!group.active()) {
            throw new IllegalStateException("Cannot enroll into inactive study group: " + group.name());
        }
        if (academicRepository.isStudentEnrolled(groupId, studentId)) {
            throw new IllegalStateException("Student is already enrolled in group: " + group.name());
        }
        int current = academicRepository.countActiveEnrollments(groupId);
        if (current >= group.maxCapacity()) {
            throw new IllegalStateException("Study group is at full capacity (" + current + "/" + group.maxCapacity() + ")");
        }
        academicRepository.enrollStudent(groupId, studentId);
    }

    public boolean removeStudentFromGroup(long groupId, long studentId) throws SQLException {
        requireWritePermission();
        return academicRepository.removeStudentFromGroup(groupId, studentId);
    }

    private void requireWritePermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can manage subjects, rooms, and groups");
        }
    }

    private String normalize(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
