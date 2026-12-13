package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.Room;
import az.edudesk.model.Student;
import az.edudesk.model.StudentStatus;
import az.edudesk.model.StudyGroup;
import az.edudesk.model.Subject;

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
 * SQLite repository managing subjects, classrooms (rooms), study groups, and group enrollments.
 */
public final class AcademicRepository {

    private final DatabaseManager databaseManager;

    public AcademicRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    // ---- Subjects ----

    public List<Subject> findSubjectsByBranch(long branchId) throws SQLException {
        String sql = """
                SELECT id, branch_id, name, description, monthly_fee_azn
                FROM subjects
                WHERE branch_id = ?
                ORDER BY name ASC
                """;
        List<Subject> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Subject(
                            rs.getLong("id"),
                            rs.getLong("branch_id"),
                            rs.getString("name"),
                            rs.getString("description"),
                            rs.getDouble("monthly_fee_azn")
                    ));
                }
            }
        }
        return list;
    }

    public Subject createSubject(Subject subject) throws SQLException {
        Objects.requireNonNull(subject, "subject must not be null");
        String sql = "INSERT INTO subjects (branch_id, name, description, monthly_fee_azn) VALUES (?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, subject.branchId());
            ps.setString(2, subject.name().trim());
            ps.setString(3, subject.description());
            ps.setDouble(4, subject.monthlyFeeAzn());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new Subject(keys.getLong(1), subject.branchId(), subject.name().trim(),
                            subject.description(), subject.monthlyFeeAzn());
                }
            }
            throw new SQLException("Failed to retrieve generated subject ID");
        }
    }

    // ---- Rooms ----

    public List<Room> findRoomsByBranch(long branchId, boolean activeOnly) throws SQLException {
        String sql = activeOnly
                ? "SELECT id, branch_id, name, capacity, floor, is_active FROM rooms WHERE branch_id = ? AND is_active = 1 ORDER BY name ASC"
                : "SELECT id, branch_id, name, capacity, floor, is_active FROM rooms WHERE branch_id = ? ORDER BY name ASC";
        List<Room> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRoom(rs));
                }
            }
        }
        return list;
    }

    public Optional<Room> findRoomById(long roomId) throws SQLException {
        String sql = "SELECT id, branch_id, name, capacity, floor, is_active FROM rooms WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRoom(rs)) : Optional.empty();
            }
        }
    }

    public Room createRoom(Room room) throws SQLException {
        Objects.requireNonNull(room, "room must not be null");
        String sql = "INSERT INTO rooms (branch_id, name, capacity, floor, is_active) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, room.branchId());
            ps.setString(2, room.name().trim());
            ps.setInt(3, room.capacity());
            ps.setString(4, room.floor());
            ps.setInt(5, room.active() ? 1 : 0);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new Room(keys.getLong(1), room.branchId(), room.name().trim(),
                            room.capacity(), room.floor(), room.active());
                }
            }
            throw new SQLException("Failed to retrieve generated room ID");
        }
    }

    public boolean setRoomActive(long roomId, boolean active) throws SQLException {
        String sql = "UPDATE rooms SET is_active = ? WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, active ? 1 : 0);
            ps.setLong(2, roomId);
            return ps.executeUpdate() > 0;
        }
    }

    // ---- Study Groups ----

    public List<GroupSummary> findGroupSummariesByBranch(long branchId, String searchQuery, boolean activeOnly)
            throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT g.id, g.branch_id, g.name, g.subject_id, g.teacher_id, g.room_id,
                       g.max_capacity, g.monthly_fee_azn, g.start_date, g.is_active,
                       sub.name AS subject_name,
                       t.full_name AS teacher_name,
                       r.name AS room_name,
                       (SELECT COUNT(*) FROM group_enrollments ge
                        WHERE ge.group_id = g.id AND ge.is_active = 1) AS enrolled_count
                FROM study_groups g
                JOIN subjects sub ON sub.id = g.subject_id
                LEFT JOIN teachers t ON t.id = g.teacher_id
                LEFT JOIN rooms r ON r.id = g.room_id
                WHERE g.branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (activeOnly) {
            sql.append(" AND g.is_active = 1");
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            String like = "%" + searchQuery.trim().toLowerCase() + "%";
            sql.append("""
                     AND (
                        LOWER(g.name) LIKE ?
                        OR LOWER(sub.name) LIKE ?
                        OR LOWER(COALESCE(t.full_name, '')) LIKE ?
                        OR LOWER(COALESCE(r.name, '')) LIKE ?
                    )
                    """);
            for (int i = 0; i < 4; i++) {
                params.add(like);
            }
        }
        sql.append(" ORDER BY g.id DESC");

        List<GroupSummary> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    StudyGroup group = mapGroup(rs);
                    list.add(new GroupSummary(
                            group,
                            rs.getString("subject_name"),
                            rs.getString("teacher_name"),
                            rs.getString("room_name"),
                            rs.getInt("enrolled_count")
                    ));
                }
            }
        }
        return list;
    }

    public Optional<StudyGroup> findGroupById(long groupId) throws SQLException {
        String sql = """
                SELECT id, branch_id, name, subject_id, teacher_id, room_id,
                       max_capacity, monthly_fee_azn, start_date, is_active
                FROM study_groups
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapGroup(rs)) : Optional.empty();
            }
        }
    }

    public StudyGroup createGroup(StudyGroup group) throws SQLException {
        Objects.requireNonNull(group, "group must not be null");
        String sql = """
                INSERT INTO study_groups (
                    branch_id, name, subject_id, teacher_id, room_id,
                    max_capacity, monthly_fee_azn, start_date, is_active
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, group.branchId());
            ps.setString(2, group.name().trim());
            ps.setLong(3, group.subjectId());
            setNullableLong(ps, 4, group.teacherId());
            setNullableLong(ps, 5, group.roomId());
            ps.setInt(6, group.maxCapacity());
            ps.setDouble(7, group.monthlyFeeAzn());
            ps.setString(8, group.startDate());
            ps.setInt(9, group.active() ? 1 : 0);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new StudyGroup(
                            keys.getLong(1), group.branchId(), group.name().trim(),
                            group.subjectId(), group.teacherId(), group.roomId(),
                            group.maxCapacity(), group.monthlyFeeAzn(), group.startDate(), group.active()
                    );
                }
            }
            throw new SQLException("Failed to retrieve generated group ID");
        }
    }

    // ---- Enrollments ----

    public List<Student> findEnrolledStudents(long groupId) throws SQLException {
        String sql = """
                SELECT s.id, s.branch_id, s.user_id, s.full_name, s.birth_date, s.phone,
                       s.parent_name, s.parent_phone, s.qr_token, s.status,
                       s.monthly_discount_pct, s.notes
                FROM group_enrollments ge
                JOIN students s ON s.id = ge.student_id
                WHERE ge.group_id = ? AND ge.is_active = 1
                ORDER BY s.full_name ASC
                """;
        List<Student> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long rawUserId = rs.getLong("user_id");
                    Long userId = rs.wasNull() ? null : rawUserId;
                    list.add(new Student(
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
                    ));
                }
            }
        }
        return list;
    }

    public int countActiveEnrollments(long groupId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM group_enrollments WHERE group_id = ? AND is_active = 1";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public boolean isStudentEnrolled(long groupId, long studentId) throws SQLException {
        String sql = "SELECT 1 FROM group_enrollments WHERE group_id = ? AND student_id = ? AND is_active = 1";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            ps.setLong(2, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public void enrollStudent(long groupId, long studentId) throws SQLException {
        String sql = """
                INSERT INTO group_enrollments (group_id, student_id, is_active)
                VALUES (?, ?, 1)
                ON CONFLICT(group_id, student_id) DO UPDATE SET is_active = 1, joined_at = datetime('now')
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            ps.setLong(2, studentId);
            ps.executeUpdate();
        }
    }

    public boolean removeStudentFromGroup(long groupId, long studentId) throws SQLException {
        String sql = "UPDATE group_enrollments SET is_active = 0 WHERE group_id = ? AND student_id = ? AND is_active = 1";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            ps.setLong(2, studentId);
            return ps.executeUpdate() > 0;
        }
    }

    private Room mapRoom(ResultSet rs) throws SQLException {
        return new Room(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getString("name"),
                rs.getInt("capacity"),
                rs.getString("floor"),
                rs.getInt("is_active") == 1
        );
    }

    private StudyGroup mapGroup(ResultSet rs) throws SQLException {
        long rawTeacher = rs.getLong("teacher_id");
        Long teacherId = rs.wasNull() ? null : rawTeacher;
        long rawRoom = rs.getLong("room_id");
        Long roomId = rs.wasNull() ? null : rawRoom;
        return new StudyGroup(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getString("name"),
                rs.getLong("subject_id"),
                teacherId,
                roomId,
                rs.getInt("max_capacity"),
                rs.getDouble("monthly_fee_azn"),
                rs.getString("start_date"),
                rs.getInt("is_active") == 1
        );
    }

    private void setNullableLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value != null) {
            ps.setLong(index, value);
        } else {
            ps.setNull(index, Types.INTEGER);
        }
    }
}
