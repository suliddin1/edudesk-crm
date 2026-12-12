package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.SalaryType;
import az.edudesk.model.Teacher;
import az.edudesk.model.TeacherProfile;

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
 * SQLite repository for {@link Teacher} CRUD, search, salary-type filtering,
 * and workload/payroll profile aggregation.
 */
public final class TeacherRepository {

    private final DatabaseManager databaseManager;

    public TeacherRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<Teacher> findByBranch(
            long branchId,
            String searchQuery,
            SalaryType salaryTypeFilter,
            Boolean activeOnly
    ) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT id, branch_id, user_id, full_name, phone, email, specialization,
                       salary_type, salary_rate, is_active
                FROM teachers
                WHERE branch_id = ?
                """);

        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (salaryTypeFilter != null) {
            sql.append(" AND salary_type = ?");
            params.add(salaryTypeFilter.name());
        }
        if (activeOnly != null) {
            sql.append(" AND is_active = ?");
            params.add(activeOnly ? 1 : 0);
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            String like = "%" + searchQuery.trim().toLowerCase() + "%";
            sql.append("""
                     AND (
                        LOWER(full_name) LIKE ?
                        OR LOWER(phone) LIKE ?
                        OR LOWER(COALESCE(email, '')) LIKE ?
                        OR LOWER(COALESCE(specialization, '')) LIKE ?
                    )
                    """);
            for (int i = 0; i < 4; i++) {
                params.add(like);
            }
        }
        sql.append(" ORDER BY id DESC");

        List<Teacher> list = new ArrayList<>();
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

    public Optional<Teacher> findById(long id) throws SQLException {
        String sql = """
                SELECT id, branch_id, user_id, full_name, phone, email, specialization,
                       salary_type, salary_rate, is_active
                FROM teachers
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

    public Teacher create(Teacher teacher) throws SQLException {
        Objects.requireNonNull(teacher, "teacher must not be null");
        String sql = """
                INSERT INTO teachers (
                    branch_id, user_id, full_name, phone, email, specialization,
                    salary_type, salary_rate, is_active
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, teacher.branchId());
            if (teacher.userId() != null) {
                ps.setLong(2, teacher.userId());
            } else {
                ps.setNull(2, Types.INTEGER);
            }
            ps.setString(3, teacher.fullName().trim());
            ps.setString(4, teacher.phone().trim());
            ps.setString(5, teacher.email());
            ps.setString(6, teacher.specialization());
            ps.setString(7, teacher.salaryType().name());
            ps.setDouble(8, teacher.salaryRate());
            ps.setInt(9, teacher.active() ? 1 : 0);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return new Teacher(
                            id, teacher.branchId(), teacher.userId(), teacher.fullName().trim(),
                            teacher.phone().trim(), teacher.email(), teacher.specialization(),
                            teacher.salaryType(), teacher.salaryRate(), teacher.active()
                    );
                }
            }
            throw new SQLException("Failed to retrieve generated teacher ID");
        }
    }

    public boolean update(Teacher teacher) throws SQLException {
        Objects.requireNonNull(teacher, "teacher must not be null");
        String sql = """
                UPDATE teachers
                SET full_name = ?, phone = ?, email = ?, specialization = ?,
                    salary_type = ?, salary_rate = ?, is_active = ?
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, teacher.fullName().trim());
            ps.setString(2, teacher.phone().trim());
            ps.setString(3, teacher.email());
            ps.setString(4, teacher.specialization());
            ps.setString(5, teacher.salaryType().name());
            ps.setDouble(6, teacher.salaryRate());
            ps.setInt(7, teacher.active() ? 1 : 0);
            ps.setLong(8, teacher.id());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean setActive(long teacherId, boolean active) throws SQLException {
        String sql = "UPDATE teachers SET is_active = ? WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, active ? 1 : 0);
            ps.setLong(2, teacherId);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<TeacherProfile> loadTeacherProfile(long teacherId) throws SQLException {
        Optional<Teacher> teacherOpt = findById(teacherId);
        if (teacherOpt.isEmpty()) {
            return Optional.empty();
        }
        Teacher teacher = teacherOpt.get();
        try (Connection conn = databaseManager.getConnection()) {
            List<String> groups = queryAssignedGroups(conn, teacherId);
            int studentCount = queryActiveStudentCount(conn, teacherId);
            int weeklyLessons = queryWeeklyLessonsCount(conn, teacherId);
            double expectedRevenue = queryExpectedMonthlyRevenue(conn, teacherId);
            double estimatedPay = teacher.estimateMonthlyPay(weeklyLessons, expectedRevenue);

            return Optional.of(new TeacherProfile(
                    teacher, groups, studentCount, weeklyLessons, estimatedPay
            ));
        }
    }

    private List<String> queryAssignedGroups(Connection conn, long teacherId) throws SQLException {
        List<String> groups = new ArrayList<>();
        String sql = "SELECT name FROM study_groups WHERE teacher_id = ? AND is_active = 1 ORDER BY name ASC";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    groups.add(rs.getString("name"));
                }
            }
        }
        return groups;
    }

    private int queryActiveStudentCount(Connection conn, long teacherId) throws SQLException {
        String sql = """
                SELECT COUNT(DISTINCT ge.student_id)
                FROM group_enrollments ge
                JOIN study_groups g ON g.id = ge.group_id
                JOIN students s ON s.id = ge.student_id
                WHERE g.teacher_id = ? AND g.is_active = 1 AND ge.is_active = 1 AND s.status = 'ACTIVE'
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private int queryWeeklyLessonsCount(Connection conn, long teacherId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM schedules WHERE teacher_id = ? AND is_active = 1";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private double queryExpectedMonthlyRevenue(Connection conn, long teacherId) throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(g.monthly_fee_azn * (1.0 - s.monthly_discount_pct / 100.0)), 0.0)
                FROM group_enrollments ge
                JOIN study_groups g ON g.id = ge.group_id
                JOIN students s ON s.id = ge.student_id
                WHERE g.teacher_id = ? AND g.is_active = 1 AND ge.is_active = 1 AND s.status = 'ACTIVE'
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getDouble(1) : 0.0;
            }
        }
    }

    private Teacher mapRow(ResultSet rs) throws SQLException {
        long rawUserId = rs.getLong("user_id");
        Long userId = rs.wasNull() ? null : rawUserId;
        return new Teacher(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                userId,
                rs.getString("full_name"),
                rs.getString("phone"),
                rs.getString("email"),
                rs.getString("specialization"),
                SalaryType.valueOf(rs.getString("salary_type")),
                rs.getDouble("salary_rate"),
                rs.getInt("is_active") == 1
        );
    }
}
