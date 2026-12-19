package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.CashflowReport;
import az.edudesk.model.Expense;
import az.edudesk.model.ExpenseCategory;
import az.edudesk.model.PayrollEntry;
import az.edudesk.model.PayrollStatus;
import az.edudesk.model.SalaryType;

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
 * SQLite repository for teacher payroll calculation & payout tracking, center operating expenses,
 * and monthly branch cashflow (Kassa) aggregation.
 */
public final class PayrollAndExpenseRepository {

    public record TeacherPayDriver(
            long teacherId,
            String teacherName,
            SalaryType salaryType,
            double salaryRate,
            int lessonSessions,
            double attributedRevenueAzn,
            double computedBasePayAzn
    ) {
    }

    private final DatabaseManager databaseManager;

    public PayrollAndExpenseRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<TeacherPayDriver> computeTeacherPayDrivers(long branchId, String periodMonth) throws SQLException {
        String sql = """
                SELECT t.id AS teacher_id, t.full_name, t.salary_type, t.salary_rate,
                       (
                           SELECT COUNT(DISTINCT a.group_id || ':' || a.lesson_date)
                           FROM attendance a
                           JOIN study_groups g ON g.id = a.group_id
                           WHERE g.teacher_id = t.id AND a.lesson_date LIKE ?
                       ) AS conducted_sessions,
                       (
                           SELECT COUNT(*)
                           FROM schedules sc
                           WHERE sc.teacher_id = t.id AND sc.is_active = 1
                       ) AS weekly_slots,
                       COALESCE((
                           SELECT SUM(p.amount_azn)
                           FROM payments p
                           JOIN study_groups g ON g.id = p.group_id
                           WHERE g.teacher_id = t.id AND p.billing_month = ?
                       ), 0.0) AS attributed_revenue
                FROM teachers t
                WHERE t.branch_id = ? AND t.is_active = 1
                ORDER BY t.full_name ASC
                """;
        List<TeacherPayDriver> drivers = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodMonth + "-%");
            ps.setString(2, periodMonth);
            ps.setLong(3, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SalaryType type = SalaryType.valueOf(rs.getString("salary_type"));
                    double rate = rs.getDouble("salary_rate");
                    int conducted = rs.getInt("conducted_sessions");
                    int weeklySlots = rs.getInt("weekly_slots");
                    int effectiveSessions = conducted > 0 ? conducted : weeklySlots * 4;
                    double revenue = round2(rs.getDouble("attributed_revenue"));

                    double base = switch (type) {
                        case FIXED -> round2(rate);
                        case HOURLY -> round2(rate * effectiveSessions);
                        case PERCENTAGE -> round2(revenue * (rate / 100.0));
                    };

                    drivers.add(new TeacherPayDriver(
                            rs.getLong("teacher_id"),
                            rs.getString("full_name"),
                            type,
                            rate,
                            effectiveSessions,
                            revenue,
                            base
                    ));
                }
            }
        }
        return drivers;
    }

    /**
     * Inserts or updates PENDING payroll entries for the given month without modifying already PAID rows.
     */
    public int syncPendingPayroll(long branchId, String periodMonth, List<TeacherPayDriver> drivers) throws SQLException {
        if (drivers == null || drivers.isEmpty()) {
            return 0;
        }
        String checkSql = "SELECT id, bonus_azn, status FROM payroll WHERE teacher_id = ? AND period_month = ?";
        String insertSql = """
                INSERT INTO payroll (branch_id, teacher_id, period_month, base_amount_azn, bonus_azn, total_azn, status)
                VALUES (?, ?, ?, ?, 0.0, ?, 'PENDING')
                """;
        String updateSql = """
                UPDATE payroll
                SET base_amount_azn = ?, total_azn = ?
                WHERE id = ? AND status = 'PENDING'
                """;

        int synced = 0;
        try (Connection conn = databaseManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try (PreparedStatement check = conn.prepareStatement(checkSql);
                 PreparedStatement insert = conn.prepareStatement(insertSql);
                 PreparedStatement update = conn.prepareStatement(updateSql)) {
                for (TeacherPayDriver d : drivers) {
                    check.setLong(1, d.teacherId());
                    check.setString(2, periodMonth);
                    try (ResultSet rs = check.executeQuery()) {
                        if (rs.next()) {
                            String status = rs.getString("status");
                            if ("PAID".equalsIgnoreCase(status)) {
                                continue;
                            }
                            long id = rs.getLong("id");
                            double existingBonus = rs.getDouble("bonus_azn");
                            update.setDouble(1, d.computedBasePayAzn());
                            update.setDouble(2, round2(d.computedBasePayAzn() + existingBonus));
                            update.setLong(3, id);
                            update.executeUpdate();
                            synced++;
                        } else {
                            insert.setLong(1, branchId);
                            insert.setLong(2, d.teacherId());
                            insert.setString(3, periodMonth);
                            insert.setDouble(4, d.computedBasePayAzn());
                            insert.setDouble(5, d.computedBasePayAzn());
                            insert.executeUpdate();
                            synced++;
                        }
                    }
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
        return synced;
    }

    public List<PayrollEntry> findPayrollByMonth(long branchId, String periodMonth) throws SQLException {
        String sql = """
                SELECT pr.id, pr.branch_id, pr.teacher_id, t.full_name AS teacher_name,
                       t.salary_type, t.salary_rate, pr.period_month,
                       pr.base_amount_azn, pr.bonus_azn, pr.total_azn, pr.status, pr.paid_at,
                       (
                           SELECT COUNT(DISTINCT a.group_id || ':' || a.lesson_date)
                           FROM attendance a
                           JOIN study_groups g ON g.id = a.group_id
                           WHERE g.teacher_id = t.id AND a.lesson_date LIKE ?
                       ) AS conducted_sessions,
                       (
                           SELECT COUNT(*)
                           FROM schedules sc
                           WHERE sc.teacher_id = t.id AND sc.is_active = 1
                       ) AS weekly_slots,
                       COALESCE((
                           SELECT SUM(p.amount_azn)
                           FROM payments p
                           JOIN study_groups g ON g.id = p.group_id
                           WHERE g.teacher_id = t.id AND p.billing_month = pr.period_month
                       ), 0.0) AS attributed_revenue
                FROM payroll pr
                JOIN teachers t ON t.id = pr.teacher_id
                WHERE pr.branch_id = ? AND pr.period_month = ?
                ORDER BY t.full_name ASC
                """;
        List<PayrollEntry> entries = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodMonth + "-%");
            ps.setLong(2, branchId);
            ps.setString(3, periodMonth);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int conducted = rs.getInt("conducted_sessions");
                    int sessions = conducted > 0 ? conducted : rs.getInt("weekly_slots") * 4;
                    entries.add(new PayrollEntry(
                            rs.getLong("id"),
                            rs.getLong("branch_id"),
                            rs.getLong("teacher_id"),
                            rs.getString("teacher_name"),
                            SalaryType.valueOf(rs.getString("salary_type")),
                            rs.getDouble("salary_rate"),
                            rs.getString("period_month"),
                            round2(rs.getDouble("base_amount_azn")),
                            round2(rs.getDouble("bonus_azn")),
                            round2(rs.getDouble("total_azn")),
                            PayrollStatus.valueOf(rs.getString("status")),
                            rs.getString("paid_at"),
                            sessions,
                            round2(rs.getDouble("attributed_revenue"))
                    ));
                }
            }
        }
        return entries;
    }

    public boolean updateBonus(long payrollId, double bonusAzn) throws SQLException {
        String sql = """
                UPDATE payroll
                SET bonus_azn = ?, total_azn = ROUND(base_amount_azn + ?, 2)
                WHERE id = ? AND status = 'PENDING'
                """;
        double cleanBonus = round2(Math.max(0.0, bonusAzn));
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDouble(1, cleanBonus);
            ps.setDouble(2, cleanBonus);
            ps.setLong(3, payrollId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean markPayrollPaid(long payrollId) throws SQLException {
        String sql = """
                UPDATE payroll
                SET status = 'PAID', paid_at = datetime('now')
                WHERE id = ? AND status = 'PENDING'
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, payrollId);
            return ps.executeUpdate() > 0;
        }
    }

    public Expense createExpense(Expense expense) throws SQLException {
        Objects.requireNonNull(expense, "expense must not be null");
        String sql = """
                INSERT INTO expenses (branch_id, category, title, amount_azn, expense_date, billing_month, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, expense.branchId());
            ps.setString(2, expense.category().name());
            ps.setString(3, expense.title().trim());
            ps.setDouble(4, round2(expense.amountAzn()));
            ps.setString(5, expense.expenseDate());
            ps.setString(6, expense.billingMonth());
            ps.setString(7, expense.notes());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new Expense(
                            keys.getLong(1), expense.branchId(), expense.category(),
                            expense.title().trim(), round2(expense.amountAzn()),
                            expense.expenseDate(), expense.billingMonth(), expense.notes()
                    );
                }
            }
            throw new SQLException("Failed to retrieve generated expense ID");
        }
    }

    public List<Expense> findExpenses(long branchId, String billingMonthFilter, ExpenseCategory categoryFilter)
            throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT id, branch_id, category, title, amount_azn, expense_date, billing_month, notes
                FROM expenses
                WHERE branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (billingMonthFilter != null && !billingMonthFilter.isBlank()) {
            sql.append(" AND billing_month = ?");
            params.add(billingMonthFilter.trim());
        }
        if (categoryFilter != null) {
            sql.append(" AND category = ?");
            params.add(categoryFilter.name());
        }
        sql.append(" ORDER BY expense_date DESC, id DESC");

        List<Expense> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Expense(
                            rs.getLong("id"),
                            rs.getLong("branch_id"),
                            ExpenseCategory.valueOf(rs.getString("category")),
                            rs.getString("title"),
                            round2(rs.getDouble("amount_azn")),
                            rs.getString("expense_date"),
                            rs.getString("billing_month"),
                            rs.getString("notes")
                    ));
                }
            }
        }
        return list;
    }

    public boolean deleteExpense(long expenseId, long branchId) throws SQLException {
        String sql = "DELETE FROM expenses WHERE id = ? AND branch_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, expenseId);
            ps.setLong(2, branchId);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<PayrollEntry> findPayrollById(long payrollId) throws SQLException {
        String sql = """
                SELECT pr.id, pr.branch_id, pr.teacher_id, t.full_name AS teacher_name,
                       t.salary_type, t.salary_rate, pr.period_month,
                       pr.base_amount_azn, pr.bonus_azn, pr.total_azn, pr.status, pr.paid_at
                FROM payroll pr
                JOIN teachers t ON t.id = pr.teacher_id
                WHERE pr.id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, payrollId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new PayrollEntry(
                        rs.getLong("id"),
                        rs.getLong("branch_id"),
                        rs.getLong("teacher_id"),
                        rs.getString("teacher_name"),
                        SalaryType.valueOf(rs.getString("salary_type")),
                        rs.getDouble("salary_rate"),
                        rs.getString("period_month"),
                        round2(rs.getDouble("base_amount_azn")),
                        round2(rs.getDouble("bonus_azn")),
                        round2(rs.getDouble("total_azn")),
                        PayrollStatus.valueOf(rs.getString("status")),
                        rs.getString("paid_at"),
                        0,
                        0.0
                ));
            }
        }
    }

    public CashflowReport buildCashflowReport(long branchId, String billingMonth) throws SQLException {
        double revenue = querySingleSum(
                "SELECT COALESCE(SUM(amount_azn), 0.0) FROM payments WHERE branch_id = ? AND billing_month = ?",
                branchId, billingMonth
        );
        double payrollPaid = querySingleSum(
                "SELECT COALESCE(SUM(total_azn), 0.0) FROM payroll WHERE branch_id = ? AND period_month = ? AND status = 'PAID'",
                branchId, billingMonth
        );
        double payrollPending = querySingleSum(
                "SELECT COALESCE(SUM(total_azn), 0.0) FROM payroll WHERE branch_id = ? AND period_month = ? AND status = 'PENDING'",
                branchId, billingMonth
        );
        double expenses = querySingleSum(
                "SELECT COALESCE(SUM(amount_azn), 0.0) FROM expenses WHERE branch_id = ? AND billing_month = ?",
                branchId, billingMonth
        );
        return CashflowReport.compute(billingMonth, revenue, payrollPaid, payrollPending, expenses);
    }

    private double querySingleSum(String sql, long branchId, String month) throws SQLException {
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setString(2, month);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? round2(rs.getDouble(1)) : 0.0;
            }
        }
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
