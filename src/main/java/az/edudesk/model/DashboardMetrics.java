package az.edudesk.model;

import java.util.List;
import java.util.Map;

/**
 * Aggregated branch-level dashboard snapshot loaded from SQLite.
 */
public record DashboardMetrics(
        int activeStudents,
        int activeTeachers,
        int activeGroups,
        int openLeads,
        double attendanceRatePct,
        double monthlyRevenueAzn,
        Map<String, Double> revenueByMonth,
        Map<AttendanceStatus, Integer> attendanceBreakdown,
        List<LessonSummary> todaysLessons,
        List<NotificationLog> recentNotifications
) {
    /**
     * Compact timetable row displayed in the dashboard's today-lessons widget.
     */
    public record LessonSummary(
            String groupName,
            String teacherName,
            String roomName,
            String startTime,
            String endTime
    ) {
    }
}
