package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.ChatContact;
import az.edudesk.model.ChildLessonSlot;
import az.edudesk.model.GroupSummary;
import az.edudesk.model.MessageThreadItem;
import az.edudesk.model.Role;
import az.edudesk.model.SalaryType;
import az.edudesk.model.StudyGroup;
import az.edudesk.model.Teacher;
import az.edudesk.model.TeacherWorkspaceSummary;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite repository for Parent-Teacher-Admin direct messaging threads and
 * personal Teacher Portal group/schedule queries.
 */
public final class MessagingAndTeacherRepository {

    private final DatabaseManager databaseManager;

    public MessagingAndTeacherRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<ChatContact> findContactsForUser(long branchId, long currentUserId) throws SQLException {
        String sql = """
                SELECT u.id, u.full_name, u.role, u.email,
                       (
                           SELECT COUNT(*)
                           FROM messages m
                           WHERE m.branch_id = ?
                             AND m.sender_user_id = u.id
                             AND m.receiver_user_id = ?
                             AND m.is_read = 0
                       ) AS unread_cnt
                FROM users u
                WHERE u.branch_id = ? AND u.id <> ? AND u.is_active = 1
                ORDER BY unread_cnt DESC, u.full_name ASC
                """;
        List<ChatContact> contacts = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, currentUserId);
            ps.setLong(3, branchId);
            ps.setLong(4, currentUserId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    contacts.add(new ChatContact(
                            rs.getLong("id"),
                            rs.getString("full_name"),
                            Role.valueOf(rs.getString("role")),
                            rs.getString("email"),
                            rs.getInt("unread_cnt")
                    ));
                }
            }
        }
        return contacts;
    }

    public List<MessageThreadItem> findConversation(long branchId, long userA, long userB, int limit)
            throws SQLException {
        String sql = """
                SELECT m.id, m.branch_id, m.sender_user_id, su.full_name AS sender_name,
                       m.receiver_user_id, ru.full_name AS receiver_name,
                       m.body, m.is_read, m.sent_at
                FROM messages m
                JOIN users su ON su.id = m.sender_user_id
                JOIN users ru ON ru.id = m.receiver_user_id
                WHERE m.branch_id = ?
                  AND ((m.sender_user_id = ? AND m.receiver_user_id = ?)
                    OR (m.sender_user_id = ? AND m.receiver_user_id = ?))
                ORDER BY m.id ASC
                LIMIT ?
                """;
        List<MessageThreadItem> items = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, userA);
            ps.setLong(3, userB);
            ps.setLong(4, userB);
            ps.setLong(5, userA);
            ps.setInt(6, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(mapMessage(rs));
                }
            }
        }
        return items;
    }

    public MessageThreadItem sendMessage(long branchId, long senderUserId, long receiverUserId, String body)
            throws SQLException {
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Message body must not be blank");
        }
        String sql = """
                INSERT INTO messages (branch_id, sender_user_id, receiver_user_id, body, is_read)
                VALUES (?, ?, ?, ?, 0)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, branchId);
            ps.setLong(2, senderUserId);
            ps.setLong(3, receiverUserId);
            ps.setString(4, body.trim());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return findMessageById(conn, id).orElseThrow();
                }
            }
            throw new SQLException("Failed to retrieve generated message ID");
        }
    }

    public int markConversationAsRead(long branchId, long senderUserId, long receiverUserId) throws SQLException {
        String sql = """
                UPDATE messages
                SET is_read = 1
                WHERE branch_id = ? AND sender_user_id = ? AND receiver_user_id = ? AND is_read = 0
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, senderUserId);
            ps.setLong(3, receiverUserId);
            return ps.executeUpdate();
        }
    }

    public int countTotalUnread(long branchId, long receiverUserId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM messages WHERE branch_id = ? AND receiver_user_id = ? AND is_read = 0";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, receiverUserId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public Optional<TeacherWorkspaceSummary> loadTeacherWorkspace(long branchId, long userId, boolean fallbackToFirst)
            throws SQLException {
        try (Connection conn = databaseManager.getConnection()) {
            Optional<Teacher> teacherOpt = findTeacherByUserId(conn, branchId, userId);
            if (teacherOpt.isEmpty() && fallbackToFirst) {
                teacherOpt = findFirstActiveTeacher(conn, branchId);
            }
            if (teacherOpt.isEmpty()) {
                return Optional.empty();
            }
            Teacher teacher = teacherOpt.get();
            List<GroupSummary> groups = findTeacherGroups(conn, teacher.id());
            List<ChildLessonSlot> schedule = findTeacherSchedule(conn, teacher.id());
            int totalStudents = groups.stream().mapToInt(GroupSummary::enrolledCount).sum();
            int unread = countTotalUnread(branchId, userId);
            return Optional.of(new TeacherWorkspaceSummary(teacher, groups, schedule, totalStudents, unread));
        }
    }

    private Optional<MessageThreadItem> findMessageById(Connection conn, long id) throws SQLException {
        String sql = """
                SELECT m.id, m.branch_id, m.sender_user_id, su.full_name AS sender_name,
                       m.receiver_user_id, ru.full_name AS receiver_name,
                       m.body, m.is_read, m.sent_at
                FROM messages m
                JOIN users su ON su.id = m.sender_user_id
                JOIN users ru ON ru.id = m.receiver_user_id
                WHERE m.id = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapMessage(rs)) : Optional.empty();
            }
        }
    }

    private Optional<Teacher> findTeacherByUserId(Connection conn, long branchId, long userId) throws SQLException {
        String sql = """
                SELECT id, branch_id, user_id, full_name, phone, email, specialization, salary_type, salary_rate, is_active
                FROM teachers
                WHERE branch_id = ? AND user_id = ? AND is_active = 1
                LIMIT 1
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapTeacher(rs)) : Optional.empty();
            }
        }
    }

    private Optional<Teacher> findFirstActiveTeacher(Connection conn, long branchId) throws SQLException {
        String sql = """
                SELECT id, branch_id, user_id, full_name, phone, email, specialization, salary_type, salary_rate, is_active
                FROM teachers
                WHERE branch_id = ? AND is_active = 1
                ORDER BY id ASC
                LIMIT 1
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapTeacher(rs)) : Optional.empty();
            }
        }
    }

    private List<GroupSummary> findTeacherGroups(Connection conn, long teacherId) throws SQLException {
        String sql = """
                SELECT g.id, g.branch_id, g.name, g.subject_id, g.teacher_id, g.room_id,
                       g.max_capacity, g.monthly_fee_azn, g.start_date, g.is_active,
                       sub.name AS subject_name, t.full_name AS teacher_name, r.name AS room_name,
                       (SELECT COUNT(*) FROM group_enrollments ge
                        JOIN students s ON s.id = ge.student_id
                        WHERE ge.group_id = g.id AND ge.is_active = 1 AND s.status = 'ACTIVE') AS enrolled_cnt
                FROM study_groups g
                JOIN subjects sub ON sub.id = g.subject_id
                LEFT JOIN teachers t ON t.id = g.teacher_id
                LEFT JOIN rooms r ON r.id = g.room_id
                WHERE g.teacher_id = ? AND g.is_active = 1
                ORDER BY g.name ASC
                """;
        List<GroupSummary> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long rawRoomId = rs.getLong("room_id");
                    Long roomId = rs.wasNull() ? null : rawRoomId;
                    StudyGroup group = new StudyGroup(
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
                    list.add(new GroupSummary(
                            group,
                            rs.getString("subject_name"),
                            rs.getString("teacher_name"),
                            rs.getString("room_name"),
                            rs.getInt("enrolled_cnt")
                    ));
                }
            }
        }
        return list;
    }

    private List<ChildLessonSlot> findTeacherSchedule(Connection conn, long teacherId) throws SQLException {
        String sql = """
                SELECT sc.day_of_week, sc.start_time, sc.end_time,
                       g.name AS group_name, sub.name AS subject_name,
                       t.full_name AS teacher_name, r.name AS room_name
                FROM schedules sc
                JOIN study_groups g ON g.id = sc.group_id
                JOIN subjects sub ON sub.id = g.subject_id
                JOIN teachers t ON t.id = sc.teacher_id
                JOIN rooms r ON r.id = sc.room_id
                WHERE sc.teacher_id = ? AND sc.is_active = 1
                ORDER BY sc.day_of_week ASC, sc.start_time ASC
                """;
        List<ChildLessonSlot> slots = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, teacherId);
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

    private MessageThreadItem mapMessage(ResultSet rs) throws SQLException {
        return new MessageThreadItem(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getLong("sender_user_id"),
                rs.getString("sender_name"),
                rs.getLong("receiver_user_id"),
                rs.getString("receiver_name"),
                rs.getString("body"),
                rs.getInt("is_read") == 1,
                rs.getString("sent_at")
        );
    }

    private Teacher mapTeacher(ResultSet rs) throws SQLException {
        long rawUid = rs.getLong("user_id");
        Long uid = rs.wasNull() ? null : rawUid;
        return new Teacher(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                uid,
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
