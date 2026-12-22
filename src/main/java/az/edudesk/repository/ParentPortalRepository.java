package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.ChildAttendanceDay;
import az.edudesk.model.ChildLessonSlot;
import az.edudesk.model.ChildSummary;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * SQLite repository powering the Parent & Student Portal: child discovery by parent phone
 * or student user account, monthly attendance calendars, and enrolled weekly timetables.
 */
public final class ParentPortalRepository {

    private final DatabaseManager databaseManager;

    public ParentPortalRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<ChildSummary> findChildrenByParentPhone(long branchId, String parentPhone) throws SQLException {
        String targetDigits = normalizePhoneDigits(parentPhone);
        if (targetDigits.isEmpty()) {
            return List.of();
        }
        List<Student> branchStudents = queryBranchStudents(branchId);
        List<ChildSummary> matched = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection()) {
            for (Student s : branchStudents) {
                if (phonesMatch(targetDigits, normalizePhoneDigits(s.parentPhone()))) {
                    matched.add(enrichChildSummary(conn, s));
                }
            }
        }
        return matched;
    }

    public List<ChildSummary> findStudentByUserId(long branchId, long userId) throws SQLException {
        String sql = """
                SELECT id, branch_id, user_id, full_name, birth_date, phone,
                       parent_name, parent_phone, qr_token, status, monthly_discount_pct, notes
                FROM students
                WHERE branch_id = ? AND user_id = ?
                ORDER BY full_name ASC
                """;
        List<ChildSummary> result = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(enrichChildSummary(conn, mapStudent(rs)));
                }
            }
        }
        return result;
    }

    public List<ChildSummary> findAllBranchChildren(long branchId) throws SQLException {
        List<Student> branchStudents = queryBranchStudents(branchId);
        List<ChildSummary> result = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection()) {
            for (Student s : branchStudents) {
                result.add(enrichChildSummary(conn, s));
            }
        }
        return result;
    }

    public List<ChildAttendanceDay> findChildAttendanceForMonth(long studentId, YearMonth month) throws SQLException {
        Objects.requireNonNull(month, "month must not be null");
        String sql = """
                SELECT a.lesson_date, g.name AS group_name, a.status, a.check_in_method, a.notes
                FROM attendance a
                JOIN study_groups g ON g.id = a.group_id
                WHERE a.student_id = ? AND a.lesson_date LIKE ?
                ORDER BY a.lesson_date ASC, a.id ASC
                """;
        List<ChildAttendanceDay> days = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setString(2, month.toString() + "-%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    days.add(new ChildAttendanceDay(
                            LocalDate.parse(rs.getString("lesson_date")),
                            rs.getString("group_name"),
                            AttendanceStatus.valueOf(rs.getString("status")),
                            "QR".equalsIgnoreCase(rs.getString("check_in_method")),
                            rs.getString("notes")
                    ));
                }
            }
        }
        return days;
    }

    public List<ChildLessonSlot> findChildWeeklySchedule(long studentId) throws SQLException {
        String sql = """
                SELECT sc.day_of_week, sc.start_time, sc.end_time,
                       g.name AS group_name, sub.name AS subject_name,
                       t.full_name AS teacher_name, r.name AS room_name
                FROM group_enrollments ge
                JOIN study_groups g ON g.id = ge.group_id
                JOIN subjects sub ON sub.id = g.subject_id
                JOIN schedules sc ON sc.group_id = g.id AND sc.is_active = 1
                JOIN teachers t ON t.id = sc.teacher_id
                JOIN rooms r ON r.id = sc.room_id
                WHERE ge.student_id = ? AND ge.is_active = 1 AND g.is_active = 1
                ORDER BY sc.day_of_week ASC, sc.start_time ASC
                """;
        List<ChildLessonSlot> slots = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    slots.add(new ChildLessonSlot(
                            rs.getInt("day_of_week"),
                            rs.getString("start_time"),
                            rs.getString("end_time"),
                            rs.getString("group_name"),
                            rs.getString("subject_name"),
                            rs.getString("teacher_name"),
                            rs.getString("room_name")
                    ));
                }
            }
        }
        return slots;
    }

    private List<Student> queryBranchStudents(long branchId) throws SQLException {
        String sql = """
                SELECT id, branch_id, user_id, full_name, birth_date, phone,
                       parent_name, parent_phone, qr_token, status, monthly_discount_pct, notes
                FROM students
                WHERE branch_id = ?
                ORDER BY full_name ASC
                """;
        List<Student> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapStudent(rs));
                }
            }
        }
        return list;
    }

    private ChildSummary enrichChildSummary(Connection conn, Student student) throws SQLException {
        List<String> groups = new ArrayList<>();
        String groupSql = """
                SELECT g.name
                FROM group_enrollments ge
                JOIN study_groups g ON g.id = ge.group_id
                WHERE ge.student_id = ? AND ge.is_active = 1 AND g.is_active = 1
                ORDER BY g.name ASC
                """;
        try (PreparedStatement ps = conn.prepareStatement(groupSql)) {
            ps.setLong(1, student.id());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    groups.add(rs.getString("name"));
                }
            }
        }

        int attended = 0;
        int total = 0;
        String attSql = """
                SELECT SUM(CASE WHEN status IN ('PRESENT', 'LATE') THEN 1 ELSE 0 END) AS attended,
                       COUNT(*) AS total
                FROM attendance
                WHERE student_id = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(attSql)) {
            ps.setLong(1, student.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    attended = rs.getInt("attended");
                    total = rs.getInt("total");
                }
            }
        }
        double rate = total == 0 ? 100.0 : Math.round((attended * 1000.0) / total) / 10.0;

        int weeklyLessons = 0;
        String schedSql = """
                SELECT COUNT(*)
                FROM group_enrollments ge
                JOIN schedules sc ON sc.group_id = ge.group_id AND sc.is_active = 1
                WHERE ge.student_id = ? AND ge.is_active = 1
                """;
        try (PreparedStatement ps = conn.prepareStatement(schedSql)) {
            ps.setLong(1, student.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    weeklyLessons = rs.getInt(1);
                }
            }
        }

        return new ChildSummary(student, groups, attended, total, rate, weeklyLessons);
    }

    private Student mapStudent(ResultSet rs) throws SQLException {
        long rawUserId = rs.getLong("user_id");
        Long userId = rs.wasNull() ? null : rawUserId;
        return new Student(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                userId,
                rs.getString("full_name"),
                rs.getString("birth_date"),
                rs.getString("phone"),
                rs.getString("parent_name"),
                rs.getString("parent_phone"),
                rs.getString("qr_token"),
                StudentStatus.valueOf(rs.getString("status")),
                rs.getDouble("monthly_discount_pct"),
                rs.getString("notes")
        );
    }

    private static String normalizePhoneDigits(String phone) {
        return phone == null ? "" : phone.replaceAll("\\D", "");
    }

    private static boolean phonesMatch(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        // Match last 9 digits (Azerbaijan mobile format 50/55/70/77 + 7 digits)
        int len = 9;
        return a.length() >= len && b.length() >= len
                && a.substring(a.length() - len).equals(b.substring(b.length() - len));
    }
}
