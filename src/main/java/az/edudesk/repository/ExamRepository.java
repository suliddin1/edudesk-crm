package az.edudesk.repository;

import az.edudesk.config.BrandConfig;
import az.edudesk.db.DatabaseManager;
import az.edudesk.model.Exam;
import az.edudesk.model.ExamScoreRow;
import az.edudesk.model.ExamSummary;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite repository for exam definitions, grading sheet loading, transactional score upserts,
 * and automated parent exam-result WhatsApp notifications.
 */
public final class ExamRepository {

    public static final String EXAM_RESULT_TEMPLATE = "EXAM_RESULT";

    private final DatabaseManager databaseManager;

    public ExamRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<ExamSummary> findExamSummaries(long branchId, Long groupIdFilter) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT e.id, e.branch_id, e.group_id, e.title, e.exam_date, e.max_score,
                       g.name AS group_name, sub.name AS subject_name,
                       (SELECT COUNT(*) FROM exam_results er WHERE er.exam_id = e.id) AS graded_cnt,
                       (SELECT COUNT(*) FROM group_enrollments ge
                        JOIN students s ON s.id = ge.student_id
                        WHERE ge.group_id = e.group_id AND ge.is_active = 1 AND s.status = 'ACTIVE') AS enrolled_cnt,
                       COALESCE((SELECT AVG(er.score) FROM exam_results er WHERE er.exam_id = e.id), 0.0) AS avg_score,
                       COALESCE((SELECT MAX(er.score) FROM exam_results er WHERE er.exam_id = e.id), 0.0) AS max_obtained
                FROM exams e
                JOIN study_groups g ON g.id = e.group_id
                JOIN subjects sub ON sub.id = g.subject_id
                WHERE e.branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);
        if (groupIdFilter != null) {
            sql.append(" AND e.group_id = ?");
            params.add(groupIdFilter);
        }
        sql.append(" ORDER BY e.exam_date DESC, e.id DESC");

        List<ExamSummary> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapSummary(rs));
                }
            }
        }
        return list;
    }

    public Optional<ExamSummary> findSummaryById(long examId) throws SQLException {
        String sql = """
                SELECT e.id, e.branch_id, e.group_id, e.title, e.exam_date, e.max_score,
                       g.name AS group_name, sub.name AS subject_name,
                       (SELECT COUNT(*) FROM exam_results er WHERE er.exam_id = e.id) AS graded_cnt,
                       (SELECT COUNT(*) FROM group_enrollments ge
                        JOIN students s ON s.id = ge.student_id
                        WHERE ge.group_id = e.group_id AND ge.is_active = 1 AND s.status = 'ACTIVE') AS enrolled_cnt,
                       COALESCE((SELECT AVG(er.score) FROM exam_results er WHERE er.exam_id = e.id), 0.0) AS avg_score,
                       COALESCE((SELECT MAX(er.score) FROM exam_results er WHERE er.exam_id = e.id), 0.0) AS max_obtained
                FROM exams e
                JOIN study_groups g ON g.id = e.group_id
                JOIN subjects sub ON sub.id = g.subject_id
                WHERE e.id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, examId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapSummary(rs)) : Optional.empty();
            }
        }
    }

    public Optional<Exam> findById(long examId) throws SQLException {
        String sql = "SELECT id, branch_id, group_id, title, exam_date, max_score FROM exams WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, examId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Exam(
                        rs.getLong("id"),
                        rs.getLong("branch_id"),
                        rs.getLong("group_id"),
                        rs.getString("title"),
                        rs.getString("exam_date"),
                        rs.getDouble("max_score")
                ));
            }
        }
    }

    public Exam createExam(Exam exam) throws SQLException {
        Objects.requireNonNull(exam, "exam must not be null");
        String sql = """
                INSERT INTO exams (branch_id, group_id, title, exam_date, max_score)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, exam.branchId());
            ps.setLong(2, exam.groupId());
            ps.setString(3, exam.title().trim());
            ps.setString(4, exam.examDate());
            ps.setDouble(5, round2(exam.maxScore()));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new Exam(
                            keys.getLong(1), exam.branchId(), exam.groupId(),
                            exam.title().trim(), exam.examDate(), round2(exam.maxScore())
                    );
                }
            }
            throw new SQLException("Failed to retrieve generated exam ID");
        }
    }

    public boolean deleteExam(long examId, long branchId) throws SQLException {
        String sql = "DELETE FROM exams WHERE id = ? AND branch_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, examId);
            ps.setLong(2, branchId);
            return ps.executeUpdate() > 0;
        }
    }

    public List<ExamScoreRow> loadGradingSheet(long examId) throws SQLException {
        Optional<Exam> examOpt = findById(examId);
        if (examOpt.isEmpty()) {
            return List.of();
        }
        Exam exam = examOpt.get();
        String sql = """
                SELECT s.id AS student_id, s.full_name, s.qr_token, s.parent_phone,
                       er.score, er.remarks
                FROM students s
                LEFT JOIN exam_results er ON er.exam_id = ? AND er.student_id = s.id
                WHERE s.id IN (
                    SELECT ge.student_id
                    FROM group_enrollments ge
                    WHERE ge.group_id = ? AND ge.is_active = 1
                    UNION
                    SELECT er2.student_id
                    FROM exam_results er2
                    WHERE er2.exam_id = ?
                )
                ORDER BY s.full_name ASC
                """;
        List<ExamScoreRow> rows = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, examId);
            ps.setLong(2, exam.groupId());
            ps.setLong(3, examId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    double rawScore = rs.getDouble("score");
                    Double score = rs.wasNull() ? null : round2(rawScore);
                    rows.add(new ExamScoreRow(
                            rs.getLong("student_id"),
                            rs.getString("full_name"),
                            rs.getString("qr_token"),
                            rs.getString("parent_phone"),
                            score,
                            exam.maxScore(),
                            rs.getString("remarks")
                    ));
                }
            }
        }
        return rows;
    }

    public int upsertScoresBatch(
            long examId,
            Map<Long, Double> scoresByStudent,
            Map<Long, String> remarksByStudent
    ) throws SQLException {
        if (scoresByStudent == null || scoresByStudent.isEmpty()) {
            return 0;
        }
        String sql = """
                INSERT INTO exam_results (exam_id, student_id, score, remarks)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(exam_id, student_id) DO UPDATE SET
                    score = excluded.score,
                    remarks = excluded.remarks,
                    graded_at = datetime('now')
                """;
        int count = 0;
        try (Connection conn = databaseManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (Map.Entry<Long, Double> entry : scoresByStudent.entrySet()) {
                    Long studentId = entry.getKey();
                    Double score = entry.getValue();
                    if (studentId == null || score == null) {
                        continue;
                    }
                    String rawRemark = remarksByStudent != null ? remarksByStudent.get(studentId) : null;
                    String remark = (rawRemark == null || rawRemark.isBlank()) ? null : rawRemark.trim();
                    ps.setLong(1, examId);
                    ps.setLong(2, studentId);
                    ps.setDouble(3, round2(score));
                    ps.setString(4, remark);
                    ps.addBatch();
                    count++;
                }
                if (count > 0) {
                    ps.executeBatch();
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
        return count;
    }

    public int queueExamResultNotifications(long branchId, long examId, List<Long> studentIds) throws SQLException {
        if (studentIds == null || studentIds.isEmpty()) {
            return 0;
        }
        String lookupSql = """
                SELECT s.full_name, s.parent_name, s.parent_phone,
                       e.title AS exam_title, e.max_score, er.score
                FROM exam_results er
                JOIN exams e ON e.id = er.exam_id
                JOIN students s ON s.id = er.student_id
                WHERE er.exam_id = ? AND er.student_id = ?
                """;
        String insertSql = """
                INSERT INTO notifications (
                    branch_id, recipient_phone, recipient_name, channel, template_code, message_body, status
                ) VALUES (?, ?, ?, 'WHATSAPP', ?, ?, 'QUEUED')
                """;

        int queued = 0;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement lookup = conn.prepareStatement(lookupSql);
             PreparedStatement insert = conn.prepareStatement(insertSql)) {
            for (Long studentId : studentIds) {
                lookup.setLong(1, examId);
                lookup.setLong(2, studentId);
                try (ResultSet rs = lookup.executeQuery()) {
                    if (rs.next()) {
                        String phone = rs.getString("parent_phone");
                        if (phone == null || phone.isBlank()) {
                            continue;
                        }
                        String studentName = rs.getString("full_name");
                        String parentName = rs.getString("parent_name");
                        String examTitle = rs.getString("exam_title");
                        double score = rs.getDouble("score");
                        double maxScore = rs.getDouble("max_score");
                        double pct = Math.round((score / maxScore) * 1000.0) / 10.0;

                        String body = "Hörmətli valideyn, " + studentName + " \"" + examTitle
                                + "\" imtahanında " + String.format("%.1f/%.1f (%.1f%%)", score, maxScore, pct)
                                + " nəticə əldə etdi. — " + BrandConfig.get().getAppName();

                        insert.setLong(1, branchId);
                        insert.setString(2, phone.trim());
                        insert.setString(3, parentName != null ? parentName : studentName);
                        insert.setString(4, EXAM_RESULT_TEMPLATE);
                        insert.setString(5, body);
                        insert.executeUpdate();
                        queued++;
                    }
                }
            }
        }
        return queued;
    }

    private ExamSummary mapSummary(ResultSet rs) throws SQLException {
        Exam exam = new Exam(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getLong("group_id"),
                rs.getString("title"),
                rs.getString("exam_date"),
                round2(rs.getDouble("max_score"))
        );
        return new ExamSummary(
                exam,
                rs.getString("group_name"),
                rs.getString("subject_name"),
                rs.getInt("graded_cnt"),
                rs.getInt("enrolled_cnt"),
                round2(rs.getDouble("avg_score")),
                round2(rs.getDouble("max_obtained"))
        );
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
