package az.edudesk.service;

import az.edudesk.model.AttendanceRecord;
import az.edudesk.model.AttendanceSheetRow;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.GroupAttendanceStats;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.AttendanceRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Branch-scoped attendance service supporting electronic manual roll-call sheets,
 * bulk saving, group attendance statistics, and automated WhatsApp parent absence alerts.
 */
public final class AttendanceService {

    public record RollCallSaveResult(int savedCount, int absenceAlertsQueued) {
    }

    private final AttendanceRepository attendanceRepository;
    private final SessionManager sessionManager;

    public AttendanceService(AttendanceRepository attendanceRepository, SessionManager sessionManager) {
        this.attendanceRepository = Objects.requireNonNull(attendanceRepository, "attendanceRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public boolean canRecordAttendance() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER || u.role() == Role.TEACHER)
                .orElse(false);
    }

    public List<AttendanceSheetRow> loadRollCallSheet(long groupId, LocalDate lessonDate) throws SQLException {
        Objects.requireNonNull(lessonDate, "lessonDate must not be null");
        return attendanceRepository.loadRollCallSheet(groupId, lessonDate.toString());
    }

    public GroupAttendanceStats getGroupStats(long groupId) throws SQLException {
        return attendanceRepository.computeGroupStats(groupId);
    }

    public RollCallSaveResult saveManualRollCall(
            long groupId,
            LocalDate lessonDate,
            Map<Long, AttendanceStatus> statusesByStudent,
            Map<Long, String> notesByStudent
    ) throws SQLException {
        User recorder = requireRecorderPermission();
        Objects.requireNonNull(lessonDate, "lessonDate must not be null");
        if (statusesByStudent == null || statusesByStudent.isEmpty()) {
            throw new IllegalArgumentException("At least one student attendance status must be provided");
        }

        long branchId = sessionManager.getActiveBranchId();
        String dateIso = lessonDate.toString();
        List<AttendanceRecord> batch = new ArrayList<>();
        List<Long> absentIds = new ArrayList<>();

        for (Map.Entry<Long, AttendanceStatus> entry : statusesByStudent.entrySet()) {
            Long studentId = entry.getKey();
            AttendanceStatus status = entry.getValue();
            if (studentId == null || status == null) {
                continue;
            }
            String note = notesByStudent != null ? normalize(notesByStudent.get(studentId)) : null;
            batch.add(new AttendanceRecord(
                    0L, branchId, groupId, studentId, dateIso, status, false, recorder.id(), note
            ));
            if (status == AttendanceStatus.ABSENT) {
                absentIds.add(studentId);
            }
        }

        int saved = attendanceRepository.upsertBatch(batch);
        int alerts = attendanceRepository.queueAbsenceNotifications(branchId, groupId, dateIso, absentIds);
        return new RollCallSaveResult(saved, alerts);
    }

    public RollCallSaveResult markAllPresent(long groupId, LocalDate lessonDate) throws SQLException {
        requireRecorderPermission();
        List<AttendanceSheetRow> sheet = loadRollCallSheet(groupId, lessonDate);
        if (sheet.isEmpty()) {
            return new RollCallSaveResult(0, 0);
        }
        Map<Long, AttendanceStatus> statuses = new LinkedHashMap<>();
        for (AttendanceSheetRow row : sheet) {
            statuses.put(row.studentId(), AttendanceStatus.PRESENT);
        }
        return saveManualRollCall(groupId, lessonDate, statuses, Map.of());
    }

    private User requireRecorderPermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER && user.role() != Role.TEACHER) {
            throw new SecurityException("Only ADMIN, MANAGER, or TEACHER users can record attendance");
        }
        return user;
    }

    private String normalize(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
