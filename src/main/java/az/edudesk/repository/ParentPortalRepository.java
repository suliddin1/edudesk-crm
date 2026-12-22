package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.ChildAttendanceDay;
import az.edudesk.model.ChildExamResult;
import az.edudesk.model.ChildFinanceSnapshot;
import az.edudesk.model.ChildLessonSlot;
import az.edudesk.model.ChildSummary;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.NotificationEntry;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;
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

    public List<ChildExamResult> findChildExamResults(long studentId) throws SQLException {
        String sql = """
                SELECT e.id AS exam_id, e.title AS exam_title, e.exam_date, g.name AS group_name,
                       er.score, e.max_score, er.remarks,
                       ROUND((er.score / e.max_score) * 100.0, 1) AS student_pct,
                       ROUND((
                           SELECT AVG((er2.score / e.max_score) * 100.0)
                           FROM exam_results er2
                           WHERE er2.exam_id = e.id
                       ), 1) AS group_avg_pct
                FROM exam_results er
                JOIN exams e ON e.id = er.exam_id
                JOIN study_groups g ON g.id = e.group_id
                WHERE er.student_id = ?
                ORDER BY e.exam_date ASC, e.id ASC
                """;
        List<ChildExamResult> results = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new ChildExamResult(
                            rs.getLong("exam_id"),
                            rs.getString("exam_title"),
                            rs.getString("exam_date"),
                            rs.getString("group_name"),
                            round2(rs.getDouble("score")),
                            round2(rs.getDouble("max_score")),
                            round1(rs.getDouble("student_pct")),
                            round1(rs.getDouble("group_avg_pct")),
                            rs.getString("remarks")
                    ));
                }
            }
        }
        return results;
    }

    public ChildFinanceSnapshot loadChildFinanceSnapshot(long studentId, YearMonth billingMonth) throws SQLException {
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        String monthStr = billingMonth.toString();

        double monthlyNetDue = 0.0;
        double monthlyPaid = 0.0;
        double totalAllTime = 0.0;
        List<PaymentEntry> payments = new ArrayList<>();

        try (Connection conn = databaseManager.getConnection()) {
            String dueSql = """
                    SELECT COALESCE(SUM(g.monthly_fee_azn * (1.0 - s.monthly_discount_pct / 100.0)), 0.0)
                    FROM group_enrollments ge
                    JOIN study_groups g ON g.id = ge.group_id
                    JOIN students s ON s.id = ge.student_id
                    WHERE ge.student_id = ? AND ge.is_active = 1 AND g.is_active = 1
                    """;
            try (PreparedStatement ps = conn.prepareStatement(dueSql)) {
                ps.setLong(1, studentId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        monthlyNetDue = round2(rs.getDouble(1));
                    }
                }
            }

            String paidMonthSql = """
                    SELECT COALESCE(SUM(amount_azn), 0.0)
                    FROM payments
                    WHERE student_id = ? AND billing_month = ?
                    """;
            try (PreparedStatement ps = conn.prepareStatement(paidMonthSql)) {
                ps.setLong(1, studentId);
                ps.setString(2, monthStr);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        monthlyPaid = round2(rs.getDouble(1));
                    }
                }
            }

            String payListSql = """
                    SELECT p.id, p.branch_id, b.name AS branch_name,
                           p.student_id, s.full_name AS student_name, s.parent_name, s.parent_phone,
                           p.group_id, g.name AS group_name,
                           p.amount_azn, p.payment_method, p.billing_month, p.receipt_no, p.notes, p.paid_at
                    FROM payments p
                    JOIN branches b ON b.id = p.branch_id
                    JOIN students s ON s.id = p.student_id
                    LEFT JOIN study_groups g ON g.id = p.group_id
                    WHERE p.student_id = ?
                    ORDER BY p.paid_at DESC, p.id DESC
                    LIMIT 50
                    """;
            try (PreparedStatement ps = conn.prepareStatement(payListSql)) {
                ps.setLong(1, studentId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long rawGid = rs.getLong("group_id");
                        Long gid = rs.wasNull() ? null : rawGid;
                        double amt = round2(rs.getDouble("amount_azn"));
                        totalAllTime += amt;
                        payments.add(new PaymentEntry(
                                rs.getLong("id"),
                                rs.getLong("branch_id"),
                                rs.getString("branch_name"),
                                rs.getLong("student_id"),
                                rs.getString("student_name"),
                                rs.getString("parent_name"),
                                rs.getString("parent_phone"),
                                gid,
                                rs.getString("group_name"),
                                amt,
                                PaymentMethod.valueOf(rs.getString("payment_method")),
                                rs.getString("billing_month"),
                                rs.getString("receipt_no"),
                                rs.getString("notes"),
                                rs.getString("paid_at")
                        ));
                    }
                }
            }
        }

        double remaining = round2(Math.max(0.0, monthlyNetDue - monthlyPaid));
        return new ChildFinanceSnapshot(
                studentId, monthStr, round2(totalAllTime), monthlyNetDue, monthlyPaid, remaining, payments
        );
    }

    public List<NotificationEntry> findParentNotifications(long branchId, String parentPhone, int limit)
            throws SQLException {
        String targetDigits = normalizePhoneDigits(parentPhone);
        if (targetDigits.isEmpty()) {
            return List.of();
        }
        String sql = """
                SELECT id, branch_id, recipient_phone, recipient_name, channel,
                       template_code, message_body, status, created_at, sent_at
                FROM notifications
                WHERE branch_id = ?
                ORDER BY id DESC
                LIMIT 250
                """;
        List<NotificationEntry> matched = new ArrayList<>();
        int max = Math.max(1, limit);
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next() && matched.size() < max) {
                    String phone = rs.getString("recipient_phone");
                    if (phonesMatch(targetDigits, normalizePhoneDigits(phone))) {
                        matched.add(new NotificationEntry(
                                rs.getLong("id"),
                                rs.getLong("branch_id"),
                                phone,
                                rs.getString("recipient_name"),
                                NotificationChannel.valueOf(rs.getString("channel")),
                                rs.getString("template_code"),
                                rs.getString("message_body"),
                                rs.getString("status"),
                                rs.getString("created_at"),
                                rs.getString("sent_at")
                        ));
                    }
                }
            }
        }
        return matched;
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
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
