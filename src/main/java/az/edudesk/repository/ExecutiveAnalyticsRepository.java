package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.ExecutiveAnalyticsReport;
import az.edudesk.model.GroupPerformanceRow;
import az.edudesk.model.LeadStage;
import az.edudesk.model.MonthlyFinancialPoint;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * SQLite analytics repository aggregating cross-module executive KPIs:
 * monthly P&L (revenue vs expenses), attendance rate trends, exam averages,
 * CRM stage conversion funnel, and per-group operational performance.
 */
public final class ExecutiveAnalyticsRepository {

    private final DatabaseManager databaseManager;

    public ExecutiveAnalyticsRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public ExecutiveAnalyticsReport loadExecutiveReport(long branchId, String billingMonth) throws SQLException {
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        try (Connection conn = databaseManager.getConnection()) {
            String branchName = queryBranchName(conn, branchId);
            int activeStudents = queryInt(conn,
                    "SELECT COUNT(*) FROM students WHERE branch_id = ? AND status = 'ACTIVE'", branchId);
            int activeGroups = queryInt(conn,
                    "SELECT COUNT(*) FROM study_groups WHERE branch_id = ? AND is_active = 1", branchId);
            int activeTeachers = queryInt(conn,
                    "SELECT COUNT(*) FROM teachers WHERE branch_id = ? AND is_active = 1", branchId);

            double monthlyRevenue = queryDouble(conn,
                    "SELECT COALESCE(SUM(amount_azn), 0.0) FROM payments WHERE branch_id = ? AND billing_month = ?",
                    branchId, billingMonth);
            double monthlyExpenses = queryDouble(conn,
                    "SELECT COALESCE(SUM(amount_azn), 0.0) FROM expenses WHERE branch_id = ? AND billing_month = ?",
                    branchId, billingMonth);
            double netProfit = round2(monthlyRevenue - monthlyExpenses);
            double profitMarginPct = monthlyRevenue > 0.0
                    ? round1((netProfit * 100.0) / monthlyRevenue)
                    : 0.0;

            double attendanceRatePct = queryOverallAttendanceRate(conn, branchId);
            double averageExamPct = queryOverallExamAvgPct(conn, branchId);

            Map<String, Integer> leadStageCounts = queryLeadStageCounts(conn, branchId);
            int totalLeads = leadStageCounts.values().stream().mapToInt(Integer::intValue).sum();
            int enrolledLeads = leadStageCounts.getOrDefault(LeadStage.ENROLLED.name(), 0);
            double crmConversionPct = totalLeads > 0 ? round1((enrolledLeads * 100.0) / totalLeads) : 0.0;

            List<MonthlyFinancialPoint> financialTrend = queryFinancialTrend(conn, branchId);
            Map<String, Double> attendanceTrend = queryAttendanceTrendByMonth(conn, branchId);
            List<GroupPerformanceRow> groupPerformance = queryGroupPerformance(conn, branchId, billingMonth);

            return new ExecutiveAnalyticsReport(
                    branchId,
                    branchName,
                    billingMonth,
                    activeStudents,
                    activeGroups,
                    activeTeachers,
                    round2(monthlyRevenue),
                    round2(monthlyExpenses),
                    netProfit,
                    profitMarginPct,
                    attendanceRatePct,
                    averageExamPct,
                    totalLeads,
                    enrolledLeads,
                    crmConversionPct,
                    financialTrend,
                    attendanceTrend,
                    leadStageCounts,
                    groupPerformance
            );
        }
    }

    private String queryBranchName(Connection conn, long branchId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT name FROM branches WHERE id = ?")) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("name") : "Branch #" + branchId;
            }
        }
    }

    private int queryInt(Connection conn, String sql, long branchId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private double queryDouble(Connection conn, String sql, long branchId, String billingMonth) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setString(2, billingMonth);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getDouble(1) : 0.0;
            }
        }
    }

    private double queryOverallAttendanceRate(Connection conn, long branchId) throws SQLException {
        String sql = """
                SELECT COUNT(*) AS total,
                       SUM(CASE WHEN status IN ('PRESENT', 'LATE') THEN 1 ELSE 0 END) AS attended
                FROM attendance
                WHERE branch_id = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int total = rs.getInt("total");
                    int attended = rs.getInt("attended");
                    return total == 0 ? 0.0 : round1((attended * 100.0) / total);
                }
            }
        }
        return 0.0;
    }

    private double queryOverallExamAvgPct(Connection conn, long branchId) throws SQLException {
        String sql = """
                SELECT AVG((er.score * 100.0) / e.max_score) AS avg_pct
                FROM exam_results er
                INNER JOIN exams e ON e.id = er.exam_id
                WHERE e.branch_id = ? AND e.max_score > 0
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    double val = rs.getDouble("avg_pct");
                    return rs.wasNull() ? 0.0 : round2(val);
                }
            }
        }
        return 0.0;
    }

    private Map<String, Integer> queryLeadStageCounts(Connection conn, long branchId) throws SQLException {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (LeadStage stage : LeadStage.values()) {
            counts.put(stage.name(), 0);
        }
        String sql = "SELECT stage, COUNT(*) AS cnt FROM leads WHERE branch_id = ? GROUP BY stage";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    counts.put(rs.getString("stage"), rs.getInt("cnt"));
                }
            }
        }
        return counts;
    }

    private List<MonthlyFinancialPoint> queryFinancialTrend(Connection conn, long branchId) throws SQLException {
        Map<String, Double> revMap = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT billing_month, COALESCE(SUM(amount_azn), 0.0) AS total
                FROM payments
                WHERE branch_id = ?
                GROUP BY billing_month
                ORDER BY billing_month ASC
                """)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    revMap.put(rs.getString("billing_month"), round2(rs.getDouble("total")));
                }
            }
        }

        Map<String, Double> expMap = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement("""
                SELECT billing_month, COALESCE(SUM(amount_azn), 0.0) AS total
                FROM expenses
                WHERE branch_id = ?
                GROUP BY billing_month
                ORDER BY billing_month ASC
                """)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    expMap.put(rs.getString("billing_month"), round2(rs.getDouble("total")));
                }
            }
        }

        TreeSet<String> allMonths = new TreeSet<>();
        allMonths.addAll(revMap.keySet());
        allMonths.addAll(expMap.keySet());

        List<MonthlyFinancialPoint> points = new ArrayList<>();
        for (String month : allMonths) {
            double rev = revMap.getOrDefault(month, 0.0);
            double exp = expMap.getOrDefault(month, 0.0);
            points.add(new MonthlyFinancialPoint(month, rev, exp, round2(rev - exp)));
        }
        return points;
    }

    private Map<String, Double> queryAttendanceTrendByMonth(Connection conn, long branchId) throws SQLException {
        Map<String, Double> trend = new LinkedHashMap<>();
        String sql = """
                SELECT substr(lesson_date, 1, 7) AS ym,
                       COUNT(*) AS total,
                       SUM(CASE WHEN status IN ('PRESENT', 'LATE') THEN 1 ELSE 0 END) AS attended
                FROM attendance
                WHERE branch_id = ?
                GROUP BY ym
                ORDER BY ym ASC
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int total = rs.getInt("total");
                    int attended = rs.getInt("attended");
                    double pct = total == 0 ? 0.0 : round1((attended * 100.0) / total);
                    trend.put(rs.getString("ym"), pct);
                }
            }
        }
        return trend;
    }

    private List<GroupPerformanceRow> queryGroupPerformance(Connection conn, long branchId, String billingMonth)
            throws SQLException {
        String sql = """
                SELECT g.id AS group_id,
                       g.name AS group_name,
                       sub.name AS subject_name,
                       g.max_capacity,
                       (SELECT COUNT(*) FROM group_enrollments ge WHERE ge.group_id = g.id) AS enrolled_count,
                       (SELECT CASE WHEN COUNT(*) = 0 THEN 0.0
                                    ELSE (SUM(CASE WHEN a.status IN ('PRESENT', 'LATE') THEN 1 ELSE 0 END) * 100.0) / COUNT(*)
                               END
                        FROM attendance a WHERE a.group_id = g.id) AS att_pct,
                       (SELECT COALESCE(AVG((er.score * 100.0) / e.max_score), 0.0)
                        FROM exam_results er
                        INNER JOIN exams e ON e.id = er.exam_id
                        WHERE e.group_id = g.id AND e.max_score > 0) AS exam_pct,
                       (SELECT COALESCE(SUM(p.amount_azn), 0.0)
                        FROM payments p
                        WHERE p.group_id = g.id AND p.billing_month = ?) AS rev_azn
                FROM study_groups g
                INNER JOIN subjects sub ON sub.id = g.subject_id
                WHERE g.branch_id = ? AND g.is_active = 1
                ORDER BY rev_azn DESC, g.name ASC
                """;
        List<GroupPerformanceRow> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, billingMonth);
            ps.setLong(2, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int enrolled = rs.getInt("enrolled_count");
                    int capacity = rs.getInt("max_capacity");
                    double occupancy = capacity > 0 ? round1((enrolled * 100.0) / capacity) : 0.0;
                    rows.add(new GroupPerformanceRow(
                            rs.getLong("group_id"),
                            rs.getString("group_name"),
                            rs.getString("subject_name"),
                            enrolled,
                            capacity,
                            occupancy,
                            round1(rs.getDouble("att_pct")),
                            round2(rs.getDouble("exam_pct")),
                            round2(rs.getDouble("rev_azn"))
                    ));
                }
            }
        }
        return rows;
    }

    private double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
