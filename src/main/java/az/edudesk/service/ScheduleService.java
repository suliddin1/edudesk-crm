package az.edudesk.service;

import az.edudesk.model.Role;
import az.edudesk.model.ScheduleConflict;
import az.edudesk.model.ScheduleEntry;
import az.edudesk.model.ScheduleSlot;
import az.edudesk.model.User;
import az.edudesk.repository.ScheduleRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;

/**
 * Branch-scoped timetable service enforcing RBAC permissions and room/teacher/group
 * conflict detection before persisting schedule slots.
 */
public final class ScheduleService {

    private final ScheduleRepository scheduleRepository;
    private final SessionManager sessionManager;
    private final ScheduleConflictDetector conflictDetector;

    public ScheduleService(ScheduleRepository scheduleRepository, SessionManager sessionManager) {
        this(scheduleRepository, sessionManager, new ScheduleConflictDetector());
    }

    public ScheduleService(
            ScheduleRepository scheduleRepository,
            SessionManager sessionManager,
            ScheduleConflictDetector conflictDetector
    ) {
        this.scheduleRepository = Objects.requireNonNull(scheduleRepository, "scheduleRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
        this.conflictDetector = Objects.requireNonNull(conflictDetector, "conflictDetector must not be null");
    }

    public boolean canManageSchedule() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public List<ScheduleEntry> listWeeklySchedule(
            Integer dayOfWeek,
            Long groupId,
            Long teacherId,
            Long roomId
    ) throws SQLException {
        return scheduleRepository.findByBranch(
                sessionManager.getActiveBranchId(),
                dayOfWeek,
                groupId,
                teacherId,
                roomId
        );
    }

    public List<ScheduleEntry> listByDayOfWeek(int dayOfWeek) throws SQLException {
        return scheduleRepository.findActiveEntriesForDay(sessionManager.getActiveBranchId(), dayOfWeek);
    }

    public List<ScheduleConflict> previewConflicts(ScheduleSlot candidate) throws SQLException {
        Objects.requireNonNull(candidate, "candidate must not be null");
        List<ScheduleEntry> sameDay = scheduleRepository.findActiveEntriesForDay(
                candidate.branchId(),
                candidate.dayOfWeek()
        );
        return conflictDetector.detect(candidate, sameDay);
    }

    public ScheduleSlot createSlot(
            long groupId,
            long teacherId,
            long roomId,
            int dayOfWeek,
            LocalTime startTime,
            LocalTime endTime
    ) throws SQLException {
        requireWritePermission();
        long branchId = sessionManager.getActiveBranchId();
        ScheduleSlot candidate = new ScheduleSlot(
                0L, branchId, groupId, teacherId, roomId, dayOfWeek, startTime, endTime, true
        );
        List<ScheduleConflict> conflicts = previewConflicts(candidate);
        if (!conflicts.isEmpty()) {
            throw new ScheduleConflictException(conflicts);
        }
        return scheduleRepository.create(candidate);
    }

    public ScheduleSlot rescheduleSlot(
            long scheduleId,
            long teacherId,
            long roomId,
            int dayOfWeek,
            LocalTime startTime,
            LocalTime endTime
    ) throws SQLException {
        requireWritePermission();
        ScheduleSlot existing = scheduleRepository.findById(scheduleId)
                .orElseThrow(() -> new IllegalArgumentException("Schedule slot not found: " + scheduleId));

        ScheduleSlot updated = new ScheduleSlot(
                existing.id(),
                existing.branchId(),
                existing.groupId(),
                teacherId,
                roomId,
                dayOfWeek,
                startTime,
                endTime,
                true
        );
        List<ScheduleConflict> conflicts = previewConflicts(updated);
        if (!conflicts.isEmpty()) {
            throw new ScheduleConflictException(conflicts);
        }
        scheduleRepository.update(updated);
        return updated;
    }

    public boolean cancelSlot(long scheduleId) throws SQLException {
        requireWritePermission();
        return scheduleRepository.deactivate(scheduleId);
    }

    private void requireWritePermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can modify the timetable");
        }
    }
}
