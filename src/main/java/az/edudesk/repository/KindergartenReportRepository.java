package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.ChildMood;
import az.edudesk.model.KindergartenDailyReport;
import az.edudesk.model.MealStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite repository for kindergarten daily care reports (meals, nap time, mood, activities)
 * and queuing parent daily report WhatsApp summaries.
 */
public final class KindergartenReportRepository {

    private static final String BASE_SELECT = """
            SELECT r.id, r.branch_id, r.student_id,
                   s.full_name AS student_name,
                   COALESCE(s.parent_name, '') AS parent_name,
                   COALESCE(s.parent_phone, '') AS parent_phone,
                   r.report_date, r.meal_status, r.meal_notes,
                   r.nap_minutes, r.nap_notes, r.mood,
                   r.activities_summary, r.teacher_notes,
                   r.recorded_by, r.created_at
            FROM kindergarten_daily_reports r
            INNER JOIN students s ON s.id = r.student_id
            """;

    private final DatabaseManager databaseManager;

    public KindergartenReportRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public KindergartenDailyReport upsertReport(
            long branchId,
            long studentId,
            LocalDate reportDate,
            MealStatus mealStatus,
            String mealNotes,
            int napMinutes,
            String napNotes,
            ChildMood mood,
            String activitiesSummary,
            String teacherNotes,
            Long recordedBy
    ) throws SQLException {
        Objects.requireNonNull(reportDate, "reportDate must not be null");
        Objects.requireNonNull(mealStatus, "mealStatus must not be null");
        Objects.requireNonNull(mood, "mood must not be null");

        String sql = """
                INSERT INTO kindergarten_daily_reports (
                    branch_id, student_id, report_date,
                    meal_status, meal_notes, nap_minutes, nap_notes,
                    mood, activities_summary, teacher_notes, recorded_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(student_id, report_date) DO UPDATE SET
                    meal_status = excluded.meal_status,
                    meal_notes = excluded.meal_notes,
                    nap_minutes = excluded.nap_minutes,
                    nap_notes = excluded.nap_notes,
                    mood = excluded.mood,
                    activities_summary = excluded.activities_summary,
                    teacher_notes = excluded.teacher_notes,
                    recorded_by = excluded.recorded_by
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, studentId);
            ps.setString(3, reportDate.toString());
            ps.setString(4, mealStatus.name());
            ps.setString(5, trimOrEmpty(mealNotes));
            ps.setInt(6, napMinutes);
            ps.setString(7, trimOrEmpty(napNotes));
            ps.setString(8, mood.name());
            ps.setString(9, trimOrEmpty(activitiesSummary));
            ps.setString(10, trimOrEmpty(teacherNotes));
            if (recordedBy == null) {
                ps.setNull(11, Types.INTEGER);
            } else {
                ps.setLong(11, recordedBy);
            }
            ps.executeUpdate();
        }
        return findByStudentAndDate(branchId, studentId, reportDate)
                .orElseThrow(() -> new SQLException("Failed to load upserted kindergarten daily report"));
    }

    public Optional<KindergartenDailyReport> findByStudentAndDate(long branchId, long studentId, LocalDate reportDate)
            throws SQLException {
        String sql = BASE_SELECT + " WHERE r.branch_id = ? AND r.student_id = ? AND r.report_date = ? LIMIT 1";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, studentId);
            ps.setString(3, reportDate.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<KindergartenDailyReport> findByBranchAndDate(long branchId, LocalDate reportDate) throws SQLException {
        Objects.requireNonNull(reportDate, "reportDate must not be null");
        String sql = BASE_SELECT + " WHERE r.branch_id = ? AND r.report_date = ? ORDER BY s.full_name ASC";
        List<KindergartenDailyReport> reports = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setString(2, reportDate.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    reports.add(mapRow(rs));
                }
            }
        }
        return reports;
    }

    public List<KindergartenDailyReport> findByStudent(long branchId, long studentId, int limit) throws SQLException {
        String sql = BASE_SELECT + " WHERE r.branch_id = ? AND r.student_id = ? ORDER BY r.report_date DESC LIMIT ?";
        List<KindergartenDailyReport> reports = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setLong(2, studentId);
            ps.setInt(3, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    reports.add(mapRow(rs));
                }
            }
        }
        return reports;
    }

    public boolean queueParentDailyReportNotification(long branchId, KindergartenDailyReport report, String messageBody)
            throws SQLException {
        Objects.requireNonNull(report, "report must not be null");
        if (report.parentPhone() == null || report.parentPhone().isBlank()) {
            return false;
        }
        String sql = """
                INSERT INTO notifications (
                    branch_id, recipient_phone, recipient_name,
                    channel, template_code, message_body, status
                ) VALUES (?, ?, ?, 'WHATSAPP', 'KINDERGARTEN_DAILY_REPORT', ?, 'QUEUED')
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setString(2, report.parentPhone().trim());
            ps.setString(3, report.parentName() == null ? "" : report.parentName().trim());
            ps.setString(4, messageBody);
            return ps.executeUpdate() > 0;
        }
    }

    private KindergartenDailyReport mapRow(ResultSet rs) throws SQLException {
        long recBy = rs.getLong("recorded_by");
        Long recordedBy = rs.wasNull() ? null : recBy;
        return new KindergartenDailyReport(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getLong("student_id"),
                rs.getString("student_name"),
                rs.getString("parent_name"),
                rs.getString("parent_phone"),
                LocalDate.parse(rs.getString("report_date")),
                MealStatus.valueOf(rs.getString("meal_status")),
                rs.getString("meal_notes") == null ? "" : rs.getString("meal_notes"),
                rs.getInt("nap_minutes"),
                rs.getString("nap_notes") == null ? "" : rs.getString("nap_notes"),
                ChildMood.valueOf(rs.getString("mood")),
                rs.getString("activities_summary") == null ? "" : rs.getString("activities_summary"),
                rs.getString("teacher_notes") == null ? "" : rs.getString("teacher_notes"),
                recordedBy,
                rs.getString("created_at")
        );
    }

    private String trimOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
