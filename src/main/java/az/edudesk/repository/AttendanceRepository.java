package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.AttendanceHistoryEntry;
import az.edudesk.model.AttendanceRecord;
import az.edudesk.model.AttendanceSheetRow;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.GroupAttendanceStats;
import az.edudesk.model.StudentAttendanceSummary;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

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

    public boolean isStudentEnrolledInGroup(long groupId, long studentId) throws SQLException {
        String sql = """
                SELECT 1
                FROM group_enrollments
                WHERE group_id = ? AND student_id = ? AND is_active = 1
                LIMIT 1
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            ps.setLong(2, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public Optional<String> findGroupName(long groupId) throws SQLException {
        String sql = "SELECT name FROM study_groups WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString("name")) : Optional.empty();
            }
        }
    }

    public Optional<AttendanceRecord> findExistingAttendance(long groupId, long studentId, String lessonDate)
            throws SQLException {
        String sql = """
                SELECT id, branch_id, group_id, student_id, lesson_date, status, check_in_method, recorded_by, notes
                FROM attendance
                WHERE group_id = ? AND student_id = ? AND lesson_date = ?
                LIMIT 1
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, groupId);
            ps.setLong(2, studentId);
            ps.setString(3, lessonDate);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                long rawBy = rs.getLong("recorded_by");
                Long recordedBy = rs.wasNull() ? null : rawBy;
                return Optional.of(new AttendanceRecord(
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

    public List<AttendanceHistoryEntry> findHistory(
            long branchId,
            Long groupIdFilter,
            String fromDate,
            String toDate,
            AttendanceStatus statusFilter,
            int limit
    ) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT a.id, a.group_id, g.name AS group_name, a.student_id,
                       s.full_name AS student_name, s.qr_token, a.lesson_date,
                       a.status, a.check_in_method, a.notes, a.recorded_at
                FROM attendance a
                JOIN study_groups g ON g.id = a.group_id
                JOIN students s ON s.id = a.student_id
                WHERE a.branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (groupIdFilter != null) {
            sql.append(" AND a.group_id = ?");
            params.add(groupIdFilter);
        }
        if (fromDate != null && !fromDate.isBlank()) {
            sql.append(" AND a.lesson_date >= ?");
            params.add(fromDate.trim());
        }
        if (toDate != null && !toDate.isBlank()) {
            sql.append(" AND a.lesson_date <= ?");
            params.add(toDate.trim());
        }
        if (statusFilter != null) {
            sql.append(" AND a.status = ?");
            params.add(statusFilter.name());
        }
        sql.append(" ORDER BY a.lesson_date DESC, a.id DESC LIMIT ?");
        params.add(Math.max(1, limit));

        List<AttendanceHistoryEntry> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new AttendanceHistoryEntry(
                            rs.getLong("id"),
                            rs.getLong("group_id"),
                            rs.getString("group_name"),
                            rs.getLong("student_id"),
                            rs.getString("student_name"),
                            rs.getString("qr_token"),
                            rs.getString("lesson_date"),
                            AttendanceStatus.valueOf(rs.getString("status")),
                            "QR".equalsIgnoreCase(rs.getString("check_in_method")),
                            rs.getString("notes"),
                            rs.getString("recorded_at")
                    ));
                }
            }
        }
        return list;
    }

    public List<StudentAttendanceSummary> summarizeByStudent(
            long branchId,
            Long groupIdFilter,
            String fromDate,
            String toDate
    ) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT s.id AS student_id, s.full_name AS student_name, s.qr_token,
                       SUM(CASE WHEN a.status = 'PRESENT' THEN 1 ELSE 0 END) AS present_cnt,
                       SUM(CASE WHEN a.status = 'LATE' THEN 1 ELSE 0 END) AS late_cnt,
                       SUM(CASE WHEN a.status = 'ABSENT' THEN 1 ELSE 0 END) AS absent_cnt,
                       SUM(CASE WHEN a.status = 'EXCUSED' THEN 1 ELSE 0 END) AS excused_cnt,
                       SUM(CASE WHEN a.check_in_method = 'QR' THEN 1 ELSE 0 END) AS qr_cnt
                FROM attendance a
                JOIN students s ON s.id = a.student_id
                WHERE a.branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (groupIdFilter != null) {
            sql.append(" AND a.group_id = ?");
            params.add(groupIdFilter);
        }
        if (fromDate != null && !fromDate.isBlank()) {
            sql.append(" AND a.lesson_date >= ?");
            params.add(fromDate.trim());
        }
        if (toDate != null && !toDate.isBlank()) {
            sql.append(" AND a.lesson_date <= ?");
            params.add(toDate.trim());
        }
        sql.append(" GROUP BY s.id, s.full_name, s.qr_token ORDER BY s.full_name ASC");

        List<StudentAttendanceSummary> summaries = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    summaries.add(new StudentAttendanceSummary(
                            rs.getLong("student_id"),
                            rs.getString("student_name"),
                            rs.getString("qr_token"),
                            rs.getInt("present_cnt"),
                            rs.getInt("late_cnt"),
                            rs.getInt("absent_cnt"),
                            rs.getInt("excused_cnt"),
                            rs.getInt("qr_cnt")
                    ));
                }
            }
        }
        return summaries;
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
