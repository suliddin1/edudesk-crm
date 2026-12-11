package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite repository for {@link Student} CRUD, search, status filtering, and QR token lookups.
 */
public final class StudentRepository {

    private final DatabaseManager databaseManager;

    public StudentRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<Student> findByBranch(long branchId, String searchQuery, StudentStatus statusFilter) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT id, branch_id, user_id, full_name, birth_date, phone,
                       parent_name, parent_phone, qr_token, status, monthly_discount_pct, notes
                FROM students
                WHERE branch_id = ?
                """);

        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (statusFilter != null) {
            sql.append(" AND status = ?");
            params.add(statusFilter.name());
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            String like = "%" + searchQuery.trim().toLowerCase() + "%";
            sql.append("""
                     AND (
                        LOWER(full_name) LIKE ?
                        OR LOWER(COALESCE(phone, '')) LIKE ?
                        OR LOWER(COALESCE(parent_name, '')) LIKE ?
                        OR LOWER(parent_phone) LIKE ?
                        OR LOWER(qr_token) LIKE ?
                    )
                    """);
            for (int i = 0; i < 5; i++) {
                params.add(like);
            }
        }
        sql.append(" ORDER BY id DESC");

        List<Student> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public Optional<Student> findById(long id) throws SQLException {
        String sql = """
                SELECT id, branch_id, user_id, full_name, birth_date, phone,
                       parent_name, parent_phone, qr_token, status, monthly_discount_pct, notes
                FROM students
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Optional<Student> findByQrToken(String qrToken) throws SQLException {
        if (qrToken == null || qrToken.isBlank()) {
            return Optional.empty();
        }
        String sql = """
                SELECT id, branch_id, user_id, full_name, birth_date, phone,
                       parent_name, parent_phone, qr_token, status, monthly_discount_pct, notes
                FROM students
                WHERE UPPER(qr_token) = UPPER(?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, qrToken.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Student create(Student student) throws SQLException {
        Objects.requireNonNull(student, "student must not be null");
        String sql = """
                INSERT INTO students (
                    branch_id, user_id, full_name, birth_date, phone,
                    parent_name, parent_phone, qr_token, status, monthly_discount_pct, notes
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, student.branchId());
            if (student.userId() != null) {
                ps.setLong(2, student.userId());
            } else {
                ps.setNull(2, Types.INTEGER);
            }
            ps.setString(3, student.fullName().trim());
            ps.setString(4, student.birthDate());
            ps.setString(5, student.phone());
            ps.setString(6, student.parentName());
            ps.setString(7, student.parentPhone().trim());
            ps.setString(8, student.qrToken());
            ps.setString(9, student.status().name());
            ps.setDouble(10, student.monthlyDiscountPct());
            ps.setString(11, student.notes());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return new Student(
                            id, student.branchId(), student.userId(), student.fullName().trim(),
                            student.birthDate(), student.phone(), student.parentName(),
                            student.parentPhone().trim(), student.qrToken(), student.status(),
                            student.monthlyDiscountPct(), student.notes()
                    );
                }
            }
            throw new SQLException("Failed to retrieve generated student ID");
        }
    }

    public boolean update(Student student) throws SQLException {
        Objects.requireNonNull(student, "student must not be null");
        String sql = """
                UPDATE students
                SET full_name = ?, birth_date = ?, phone = ?, parent_name = ?,
                    parent_phone = ?, status = ?, monthly_discount_pct = ?, notes = ?
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, student.fullName().trim());
            ps.setString(2, student.birthDate());
            ps.setString(3, student.phone());
            ps.setString(4, student.parentName());
            ps.setString(5, student.parentPhone().trim());
            ps.setString(6, student.status().name());
            ps.setDouble(7, student.monthlyDiscountPct());
            ps.setString(8, student.notes());
            ps.setLong(9, student.id());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateStatus(long studentId, StudentStatus status) throws SQLException {
        Objects.requireNonNull(status, "status must not be null");
        String sql = "UPDATE students SET status = ? WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setLong(2, studentId);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<az.edudesk.model.StudentProfile> loadStudentProfile(long studentId) throws SQLException {
        Optional<Student> studentOpt = findById(studentId);
        if (studentOpt.isEmpty()) {
            return Optional.empty();
        }
        try (Connection conn = databaseManager.getConnection()) {
            List<String> groups = queryEnrolledGroups(conn, studentId);
            double totalPaid = queryTotalPaid(conn, studentId);
            int[] attendanceCounts = queryAttendanceCounts(conn, studentId);
            int attended = attendanceCounts[0];
            int total = attendanceCounts[1];
            double rate = total == 0 ? 0.0 : Math.round((attended * 1000.0) / total) / 10.0;
            Double avgExam = queryAverageExamPct(conn, studentId);

            return Optional.of(new az.edudesk.model.StudentProfile(
                    studentOpt.get(), groups, totalPaid, attended, total, rate, avgExam
            ));
        }
    }

    private List<String> queryEnrolledGroups(Connection conn, long studentId) throws SQLException {
        List<String> groups = new ArrayList<>();
        String sql = """
                SELECT g.name
                FROM group_enrollments ge
                JOIN study_groups g ON g.id = ge.group_id
                WHERE ge.student_id = ? AND ge.is_active = 1
                ORDER BY g.name ASC
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    groups.add(rs.getString("name"));
                }
            }
        }
        return groups;
    }

    private double queryTotalPaid(Connection conn, long studentId) throws SQLException {
        String sql = "SELECT COALESCE(SUM(amount_azn), 0.0) FROM payments WHERE student_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Math.round(rs.getDouble(1) * 100.0) / 100.0 : 0.0;
            }
        }
    }

    private int[] queryAttendanceCounts(Connection conn, long studentId) throws SQLException {
        String sql = """
                SELECT
                    SUM(CASE WHEN status IN ('PRESENT', 'LATE') THEN 1 ELSE 0 END) AS attended,
                    COUNT(*) AS total
                FROM attendance
                WHERE student_id = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new int[]{rs.getInt("attended"), rs.getInt("total")};
                }
                return new int[]{0, 0};
            }
        }
    }

    private Double queryAverageExamPct(Connection conn, long studentId) throws SQLException {
        String sql = """
                SELECT AVG((er.score / e.max_score) * 100.0) AS avg_pct
                FROM exam_results er
                JOIN exams e ON e.id = er.exam_id
                WHERE er.student_id = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    double val = rs.getDouble("avg_pct");
                    if (!rs.wasNull()) {
                        return Math.round(val * 10.0) / 10.0;
                    }
                }
                return null;
            }
        }
    }

    private Student mapRow(ResultSet rs) throws SQLException {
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
}
