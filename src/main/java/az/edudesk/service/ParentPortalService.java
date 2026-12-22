package az.edudesk.service;

import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.ChildAttendanceDay;
import az.edudesk.model.ChildExamResult;
import az.edudesk.model.ChildFinanceSnapshot;
import az.edudesk.model.ChildLessonSlot;
import az.edudesk.model.ChildSummary;
import az.edudesk.model.NotificationEntry;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.ParentPortalRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Parent & Student Portal service enforcing family-scoped child ownership,
 * monthly attendance calendar aggregation, weekly timetable grouping,
 * exam progress, tuition/debt snapshots, and personal notification feeds.
 */
public final class ParentPortalService {

    public record MonthlyAttendanceCalendar(
            long studentId,
            YearMonth month,
            Map<LocalDate, List<ChildAttendanceDay>> entriesByDate,
            int presentCount,
            int lateCount,
            int absentCount,
            int excusedCount,
            double attendanceRatePct
    ) {
        public int totalRecorded() {
            return presentCount + lateCount + absentCount + excusedCount;
        }
    }

    private final ParentPortalRepository portalRepository;
    private final SessionManager sessionManager;

    public ParentPortalService(ParentPortalRepository portalRepository, SessionManager sessionManager) {
        this.portalRepository = Objects.requireNonNull(portalRepository, "portalRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public List<ChildSummary> listAccessibleChildren() throws SQLException {
        User user = sessionManager.requireCurrentUser();
        long branchId = sessionManager.getActiveBranchId();
        return switch (user.role()) {
            case PARENT -> portalRepository.findChildrenByParentPhone(branchId, user.phone());
            case STUDENT -> portalRepository.findStudentByUserId(branchId, user.id());
            case ADMIN, MANAGER -> portalRepository.findAllBranchChildren(branchId);
            case TEACHER -> throw new SecurityException("Teachers cannot access the Parent Portal");
        };
    }

    public ChildSummary requireChildAccess(long studentId) throws SQLException {
        return listAccessibleChildren().stream()
                .filter(c -> c.student().id() == studentId)
                .findFirst()
                .orElseThrow(() -> new SecurityException("Access denied to student #" + studentId));
    }

    public MonthlyAttendanceCalendar getMonthlyAttendanceCalendar(long studentId, YearMonth month)
            throws SQLException {
        Objects.requireNonNull(month, "month must not be null");
        requireChildAccess(studentId);

        List<ChildAttendanceDay> raw = portalRepository.findChildAttendanceForMonth(studentId, month);
        Map<LocalDate, List<ChildAttendanceDay>> byDate = new LinkedHashMap<>();
        int present = 0;
        int late = 0;
        int absent = 0;
        int excused = 0;

        for (ChildAttendanceDay day : raw) {
            byDate.computeIfAbsent(day.lessonDate(), d -> new ArrayList<>()).add(day);
            switch (day.status()) {
                case PRESENT -> present++;
                case LATE -> late++;
                case ABSENT -> absent++;
                case EXCUSED -> excused++;
            }
        }
        int total = present + late + absent + excused;
        double rate = total == 0 ? 100.0 : Math.round(((present + late) * 1000.0) / total) / 10.0;

        return new MonthlyAttendanceCalendar(studentId, month, byDate, present, late, absent, excused, rate);
    }

    public Map<DayOfWeek, List<ChildLessonSlot>> getChildWeeklySchedule(long studentId) throws SQLException {
        requireChildAccess(studentId);
        List<ChildLessonSlot> slots = portalRepository.findChildWeeklySchedule(studentId);

        Map<DayOfWeek, List<ChildLessonSlot>> weekly = new EnumMap<>(DayOfWeek.class);
        for (DayOfWeek dow : DayOfWeek.values()) {
            weekly.put(dow, new ArrayList<>());
        }
        for (ChildLessonSlot slot : slots) {
            weekly.get(DayOfWeek.of(slot.dayOfWeek())).add(slot);
        }
        return weekly;
    }

    public List<ChildExamResult> getChildExamResults(long studentId) throws SQLException {
        requireChildAccess(studentId);
        return portalRepository.findChildExamResults(studentId);
    }

    public ChildFinanceSnapshot getChildFinanceSnapshot(long studentId, YearMonth billingMonth) throws SQLException {
        requireChildAccess(studentId);
        return portalRepository.loadChildFinanceSnapshot(studentId, billingMonth);
    }

    public List<NotificationEntry> getChildParentNotifications(long studentId, int limit) throws SQLException {
        ChildSummary child = requireChildAccess(studentId);
        return portalRepository.findParentNotifications(
                child.student().branchId(), child.student().parentPhone(), limit
        );
    }

    public boolean isPortalPrimaryRole() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.PARENT || u.role() == Role.STUDENT)
                .orElse(false);
    }
}
