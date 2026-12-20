package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.GroupExamBenchmark;
import az.edudesk.model.LeaderboardEntry;
import az.edudesk.model.StudentProgressPoint;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * SQLite analytics repository powering student exam progress timelines, group average
 * comparisons, ECTS pass-rate benchmarks, and ranked leaderboards.
 */
public final class ExamAnalyticsRepository {

    private final DatabaseManager databaseManager;

    public ExamAnalyticsRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<StudentProgressPoint> findStudentProgress(long branchId, long studentId, Long groupIdFilter)
            throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT e.id AS exam_id, e.title AS exam_title, e.exam_date,
                       g.name AS group_name, er.score, e.max_score,
                       ROUND((er.score / e.max_score) * 100.0, 1) AS student_pct,
                       ROUND((
                           SELECT AVG((er2.score / e.max_score) * 100.0)
                           FROM exam_results er2
                           WHERE er2.exam_id = e.id
                       ), 1) AS group_avg_pct
                FROM exam_results er
                JOIN exams e ON e.id = er.exam_id
                JOIN study_groups g ON g.id = e.group_id
                WHERE e.branch_id = ? AND er.student_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);
        params.add(studentId);
        if (groupIdFilter != null) {
            sql.append(" AND e.group_id = ?");
            params.add(groupIdFilter);
        }
        sql.append(" ORDER BY e.exam_date ASC, e.id ASC");

        List<StudentProgressPoint> points = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    points.add(new StudentProgressPoint(
                            rs.getLong("exam_id"),
                            rs.getString("exam_title"),
                            rs.getString("exam_date"),
                            rs.getString("group_name"),
                            round2(rs.getDouble("score")),
                            round2(rs.getDouble("max_score")),
                            round1(rs.getDouble("student_pct")),
                            round1(rs.getDouble("group_avg_pct"))
                    ));
                }
            }
        }
        return points;
    }

    public List<LeaderboardEntry> buildLeaderboard(long branchId, Long groupIdFilter, int limit) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT s.id AS student_id, s.full_name, s.qr_token,
                       g.name AS group_name,
                       (er.score / e.max_score) * 100.0 AS pct
                FROM exam_results er
                JOIN exams e ON e.id = er.exam_id
                JOIN students s ON s.id = er.student_id
                JOIN study_groups g ON g.id = e.group_id
                WHERE e.branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);
        if (groupIdFilter != null) {
            sql.append(" AND e.group_id = ?");
            params.add(groupIdFilter);
        }
        sql.append(" ORDER BY e.exam_date ASC, e.id ASC");

        Map<Long, StudentAccumulator> accumulators = new LinkedHashMap<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long studentId = rs.getLong("student_id");
                    StudentAccumulator acc = accumulators.computeIfAbsent(studentId, id -> {
                        try {
                            return new StudentAccumulator(
                                    id,
                                    rs.getString("full_name"),
                                    rs.getString("qr_token"),
                                    rs.getString("group_name")
                            );
                        } catch (SQLException ex) {
                            throw new RuntimeException(ex);
                        }
                    });
                    acc.addPct(rs.getDouble("pct"));
                }
            }
        }

        List<StudentAccumulator> sorted = new ArrayList<>(accumulators.values());
        sorted.sort(Comparator.comparingDouble(StudentAccumulator::averagePct).reversed()
                .thenComparing(Comparator.comparingDouble(StudentAccumulator::bestPct).reversed())
                .thenComparing(a -> a.studentName));

        int maxRows = Math.max(1, limit);
        List<LeaderboardEntry> board = new ArrayList<>();
        for (int i = 0; i < Math.min(sorted.size(), maxRows); i++) {
            StudentAccumulator a = sorted.get(i);
            board.add(new LeaderboardEntry(
                    i + 1,
                    a.studentId,
                    a.studentName,
                    a.qrToken,
                    a.latestGroupName,
                    a.count,
                    a.averagePct(),
                    a.bestPct(),
                    a.trendDeltaPct()
            ));
        }
        return board;
    }

    public List<GroupExamBenchmark> findGroupBenchmarks(long branchId) throws SQLException {
        String sql = """
                SELECT g.id AS group_id, g.name AS group_name, sub.name AS subject_name,
                       COUNT(DISTINCT e.id) AS exam_cnt,
                       COUNT(er.id) AS graded_cnt,
                       COALESCE(AVG((er.score / e.max_score) * 100.0), 0.0) AS avg_pct,
                       COALESCE(MAX((er.score / e.max_score) * 100.0), 0.0) AS max_pct,
                       COALESCE(MIN((er.score / e.max_score) * 100.0), 0.0) AS min_pct,
                       SUM(CASE WHEN (er.score / e.max_score) * 100.0 >= 51.0 THEN 1 ELSE 0 END) AS passed_cnt
                FROM study_groups g
                JOIN subjects sub ON sub.id = g.subject_id
                JOIN exams e ON e.group_id = g.id
                JOIN exam_results er ON er.exam_id = e.id
                WHERE g.branch_id = ?
                GROUP BY g.id, g.name, sub.name
                ORDER BY avg_pct DESC, g.name ASC
                """;
        List<GroupExamBenchmark> benchmarks = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int graded = rs.getInt("graded_cnt");
                    int passed = rs.getInt("passed_cnt");
                    double passRate = graded == 0 ? 0.0 : round1((passed * 100.0) / graded);
                    benchmarks.add(new GroupExamBenchmark(
                            rs.getLong("group_id"),
                            rs.getString("group_name"),
                            rs.getString("subject_name"),
                            rs.getInt("exam_cnt"),
                            graded,
                            round1(rs.getDouble("avg_pct")),
                            round1(rs.getDouble("max_pct")),
                            round1(rs.getDouble("min_pct")),
                            passRate
                    ));
                }
            }
        }
        return benchmarks;
    }

    private static final class StudentAccumulator {
        final long studentId;
        final String studentName;
        final String qrToken;
        final String latestGroupName;
        int count = 0;
        double sumPct = 0.0;
        double bestPct = 0.0;
        double firstPct = 0.0;
        double lastPct = 0.0;

        StudentAccumulator(long studentId, String studentName, String qrToken, String groupName) {
            this.studentId = studentId;
            this.studentName = studentName;
            this.qrToken = qrToken;
            this.latestGroupName = groupName;
        }

        void addPct(double pct) {
            if (count == 0) {
                firstPct = pct;
            }
            lastPct = pct;
            sumPct += pct;
            bestPct = Math.max(bestPct, pct);
            count++;
        }

        double averagePct() {
            return count == 0 ? 0.0 : round1(sumPct / count);
        }

        double bestPct() {
            return round1(bestPct);
        }

        double trendDeltaPct() {
            return count <= 1 ? 0.0 : round1(lastPct - firstPct);
        }
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
