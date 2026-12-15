package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.AttendanceRecord;
import az.edudesk.model.AttendanceSheetRow;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.GroupAttendanceStats;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * SQLite repository for manual & QR attendance persistence, daily roll-call loading,
 * group attendance statistics, and automated parent absence alert queueing.
 */
public final class AttendanceRepository {

    private final DatabaseManager databaseManager;

    public AttendanceRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<AttendanceSheetRow> loadRollCallSheet(long groupId, String lessonDate) throws SQLException {
        String sql = """
                SELECT s.id AS student_id, s.full_name, s.qr_token, s.parent_phone,
                       a.status, a.check_in_method, a.notes
                FROM group_enrollments ge
                JOIN students s ON s.id = ge.student_id
                LEFT JOIN attendance a
                       ON a.group_id = ge.group_id
                      AND a.student_id = ge.student_id
                      AND a.lesson_date = ?
                WHERE ge.group_id = ? AND ge.is_active = 1 AND s.status = 'ACTIVE'
                ORDER BY s.full_name ASC
                """;
        List<AttendanceSheetRow> rows = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, lessonDate);
            ps.setLong(2, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String rawStatus = rs.getString("status");
                    AttendanceStatus status = rawStatus != null ? AttendanceStatus.valueOf(rawStatus) : null;
                    boolean viaQr = "QR".equalsIgnoreCase(rs.getString("check_in_method"));
                    rows.add(new AttendanceSheetRow(
                            rs.getLong("student_id"),
                            rs.getString("full_name"),
                            rs.getString("qr_token"),
                            rs.getString("parent_phone"),
                            status,
                            viaQr,
                            rs.getString("notes")
                    ));
                }
            }
        }
        return rows;
    }

    public int upsertBatch(List<AttendanceRecord> records) throws SQLException {
        if (records == null || records.isEmpty()) {
            return 0;
        }
        String sql = """
                INSERT INTO attendance (
                    branch_id, group_id, student_id, lesson_date, status, check_in_method, recorded_by, notes
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(group_id, student_id, lesson_date) DO UPDATE SET
                    status = excluded.status,
                    check_in_method = excluded.check_in_method,
                    recorded_by = excluded.recorded_by,
                    notes = excluded.notes,
                    recorded_at = datetime('now')
                """;
        try (Connection conn = databaseManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (AttendanceRecord rec : records) {
                    bindUpsert(ps, rec);
                    ps.addBatch();
                }
                ps.executeBatch();
                conn.commit();
                return records.size();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
    }

    public void upsertSingle(AttendanceRecord record) throws SQLException {
        Objects.requireNonNull(record, "record must not be null");
        upsertBatch(List.of(record));
    }

    public GroupAttendanceStats computeGroupStats(long groupId) throws SQLException {
        String sql = "SELECT status FROM attendance WHERE group_id = ?";
        List<AttendanceStatus> statuses = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    statuses.add(AttendanceStatus.valueOf(rs.getString("status")));
                }
            }
        }
        return GroupAttendanceStats.fromStatuses(statuses);
    }

    public List<AttendanceRecord> findByStudent(long studentId, int limit) throws SQLException {
        String sql = """
                SELECT id, branch_id, group_id, student_id, lesson_date, status, check_in_method, recorded_by, notes
                FROM attendance
                WHERE student_id = ?
                ORDER BY lesson_date DESC, id DESC
                LIMIT ?
                """;
        List<AttendanceRecord> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, studentId);
            ps.setInt(2, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long rawBy = rs.getLong("recorded_by");
                    Long recordedBy = rs.wasNull() ? null : rawBy;
                    list.add(new AttendanceRecord(
                            rs.getLong("id"),
                            rs.getLong("branch_id"),
                            rs.getLong("group_id"),
                            rs.getLong("student_id"),
                            rs.getString("lesson_date"),
                            AttendanceStatus.valueOf(rs.getString("status")),
                            "QR".equalsIgnoreCase(rs.getString("check_in_method")),
                            recordedBy,
                            rs.getString("notes")
                    ));
                }
            }
        }
        return list;
    }

    public int queueAbsenceNotifications(long branchId, long groupId, String lessonDate, List<Long> absentStudentIds)
            throws SQLException {
        if (absentStudentIds == null || absentStudentIds.isEmpty()) {
            return 0;
        }
        String lookupSql = """
                SELECT s.full_name, s.parent_name, s.parent_phone, g.name AS group_name
                FROM students s
                JOIN study_groups g ON g.id = ?
                WHERE s.id = ?
                """;
        String insertSql = """
                INSERT INTO notifications (
                    branch_id, recipient_phone, recipient_name, channel, template_code, message_body, status
                ) VALUES (?, ?, ?, 'WHATSAPP', 'ATTENDANCE_ABSENT', ?, 'QUEUED')
                """;
        int queued = 0;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement lookup = conn.prepareStatement(lookupSql);
             PreparedStatement insert = conn.prepareStatement(insertSql)) {
            for (Long studentId : absentStudentIds) {
                lookup.setLong(1, groupId);
                lookup.setLong(2, studentId);
                try (ResultSet rs = lookup.executeQuery()) {
                    if (rs.next()) {
                        String studentName = rs.getString("full_name");
                        String parentName = rs.getString("parent_name");
                        String parentPhone = rs.getString("parent_phone");
                        String groupName = rs.getString("group_name");
                        String body = "Hörmətli valideyn, " + studentName + " " + lessonDate
                                + " tarixində " + groupName + " dərsində iştirak etməyib.";

                        insert.setLong(1, branchId);
                        insert.setString(2, parentPhone);
                        insert.setString(3, parentName);
                        insert.setString(4, body);
                        insert.executeUpdate();
                        queued++;
                    }
                }
            }
        }
        return queued;
    }

    private void bindUpsert(PreparedStatement ps, AttendanceRecord rec) throws SQLException {
        ps.setLong(1, rec.branchId());
        ps.setLong(2, rec.groupId());
        ps.setLong(3, rec.studentId());
        ps.setString(4, rec.lessonDate());
        ps.setString(5, rec.status().name());
        ps.setString(6, rec.viaQr() ? "QR" : "MANUAL");
        if (rec.recordedBy() != null) {
            ps.setLong(7, rec.recordedBy());
        } else {
            ps.setNull(7, Types.INTEGER);
        }
        ps.setString(8, rec.notes());
    }
}
