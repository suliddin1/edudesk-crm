package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.DashboardMetrics;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.NotificationLog;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * SQLite analytics repository that aggregates real-time KPIs, revenue trends,
 * attendance breakdowns, today's lessons, and recent notifications for a branch.
 */
public final class DashboardRepository {

    private final DatabaseManager databaseManager;

    public DashboardRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public DashboardMetrics loadBranchMetrics(long branchId, String billingMonth, int dayOfWeek) throws SQLException {
        try (Connection conn = databaseManager.getConnection()) {
            int activeStudents = queryInt(conn,
                    "SELECT COUNT(*) FROM students WHERE branch_id = ? AND status = 'ACTIVE'", branchId);
            int activeTeachers = queryInt(conn,
                    "SELECT COUNT(*) FROM teachers WHERE branch_id = ? AND is_active = 1", branchId);
            int activeGroups = queryInt(conn,
                    "SELECT COUNT(*) FROM study_groups WHERE branch_id = ? AND is_active = 1", branchId);
            int openLeads = queryInt(conn,
                    "SELECT COUNT(*) FROM leads WHERE branch_id = ? AND stage NOT IN ('ENROLLED', 'LOST')", branchId);

            double monthlyRevenue = queryMonthlyRevenue(conn, branchId, billingMonth);
            Map<String, Double> revenueByMonth = queryRevenueByMonth(conn, branchId);
            Map<AttendanceStatus, Integer> breakdown = queryAttendanceBreakdown(conn, branchId);
            double attendanceRate = computeAttendanceRate(breakdown);
            List<DashboardMetrics.LessonSummary> lessons = queryLessonsForDay(conn, branchId, dayOfWeek);
            List<NotificationLog> notifications = queryRecentNotifications(conn, branchId, 5);

            return new DashboardMetrics(
                    activeStudents,
                    activeTeachers,
                    activeGroups,
                    openLeads,
                    attendanceRate,
                    monthlyRevenue,
                    revenueByMonth,
                    breakdown,
                    lessons,
                    notifications
            );
        }
    }

    private int queryInt(Connection conn, String sql, long branchId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private double queryMonthlyRevenue(Connection conn, long branchId, String billingMonth) throws SQLException {
        String sql = "SELECT COALESCE(SUM(amount_azn), 0.0) FROM payments WHERE branch_id = ? AND billing_month = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setString(2, billingMonth);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? round2(rs.getDouble(1)) : 0.0;
            }
        }
    }

    private Map<String, Double> queryRevenueByMonth(Connection conn, long branchId) throws SQLException {
        Map<String, Double> map = new LinkedHashMap<>();
        String sql = """
                SELECT billing_month, COALESCE(SUM(amount_azn), 0.0) AS total
                FROM payments
                WHERE branch_id = ?
                GROUP BY billing_month
                ORDER BY billing_month ASC
                LIMIT 6
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getString("billing_month"), round2(rs.getDouble("total")));
                }
            }
        }
        return map;
    }

    private Map<AttendanceStatus, Integer> queryAttendanceBreakdown(Connection conn, long branchId) throws SQLException {
        Map<AttendanceStatus, Integer> map = new EnumMap<>(AttendanceStatus.class);
        for (AttendanceStatus status : AttendanceStatus.values()) {
            map.put(status, 0);
        }
        String sql = "SELECT status, COUNT(*) AS cnt FROM attendance WHERE branch_id = ? GROUP BY status";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    AttendanceStatus status = AttendanceStatus.valueOf(rs.getString("status"));
                    map.put(status, rs.getInt("cnt"));
                }
            }
        }
        return map;
    }

    private double computeAttendanceRate(Map<AttendanceStatus, Integer> breakdown) {
        int total = breakdown.values().stream().mapToInt(Integer::intValue).sum();
        if (total == 0) {
            return 0.0;
        }
        int attended = breakdown.getOrDefault(AttendanceStatus.PRESENT, 0)
                + breakdown.getOrDefault(AttendanceStatus.LATE, 0);
        return Math.round((attended * 1000.0) / total) / 10.0;
    }

    private List<DashboardMetrics.LessonSummary> queryLessonsForDay(Connection conn, long branchId, int dayOfWeek)
            throws SQLException {
        List<DashboardMetrics.LessonSummary> lessons = new ArrayList<>();
        String sql = """
                SELECT g.name AS group_name, t.full_name AS teacher_name, r.name AS room_name,
                       s.start_time, s.end_time
                FROM schedules s
                JOIN study_groups g ON g.id = s.group_id
                JOIN teachers t ON t.id = s.teacher_id
                JOIN rooms r ON r.id = s.room_id
                WHERE s.branch_id = ? AND s.day_of_week = ? AND s.is_active = 1
                ORDER BY s.start_time ASC
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setInt(2, dayOfWeek);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lessons.add(new DashboardMetrics.LessonSummary(
                            rs.getString("group_name"),
                            rs.getString("teacher_name"),
                            rs.getString("room_name"),
                            rs.getString("start_time"),
                            rs.getString("end_time")
                    ));
                }
            }
        }
        return lessons;
    }

    private List<NotificationLog> queryRecentNotifications(Connection conn, long branchId, int limit)
            throws SQLException {
        List<NotificationLog> list = new ArrayList<>();
        String sql = """
                SELECT id, branch_id, recipient_phone, recipient_name, channel, template_code, message_body, status
                FROM notifications
                WHERE branch_id = ?
                ORDER BY id DESC
                LIMIT ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new NotificationLog(
                            rs.getLong("id"),
                            rs.getLong("branch_id"),
                            rs.getString("recipient_phone"),
                            rs.getString("recipient_name"),
                            NotificationChannel.valueOf(rs.getString("channel")),
                            rs.getString("template_code"),
                            rs.getString("message_body"),
                            rs.getString("status")
                    ));
                }
            }
        }
        return list;
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
