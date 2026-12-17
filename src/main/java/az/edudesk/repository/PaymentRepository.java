package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.MonthlyRevenueSummary;
import az.edudesk.model.Payment;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;
import az.edudesk.model.TuitionQuote;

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
 * SQLite repository for student tuition payments, receipt lookups, monthly revenue breakdowns,
 * and discounted monthly tuition quote calculations.
 */
public final class PaymentRepository {

    private static final String BASE_ENTRY_SELECT = """
            SELECT p.id, p.branch_id, b.name AS branch_name,
                   p.student_id, s.full_name AS student_name, s.parent_name, s.parent_phone,
                   p.group_id, g.name AS group_name,
                   p.amount_azn, p.payment_method, p.billing_month, p.receipt_no, p.notes, p.paid_at
            FROM payments p
            JOIN branches b ON b.id = p.branch_id
            JOIN students s ON s.id = p.student_id
            LEFT JOIN study_groups g ON g.id = p.group_id
            """;

    private final DatabaseManager databaseManager;

    public PaymentRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<PaymentEntry> findByBranch(
            long branchId,
            String billingMonthFilter,
            PaymentMethod methodFilter,
            String searchQuery,
            int limit
    ) throws SQLException {
        StringBuilder sql = new StringBuilder(BASE_ENTRY_SELECT)
                .append(" WHERE p.branch_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (billingMonthFilter != null && !billingMonthFilter.isBlank()) {
            sql.append(" AND p.billing_month = ?");
            params.add(billingMonthFilter.trim());
        }
        if (methodFilter != null) {
            sql.append(" AND p.payment_method = ?");
            params.add(methodFilter.name());
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            String like = "%" + searchQuery.trim().toLowerCase() + "%";
            sql.append("""
                     AND (
                        LOWER(s.full_name) LIKE ?
                        OR LOWER(p.receipt_no) LIKE ?
                        OR LOWER(COALESCE(g.name, '')) LIKE ?
                        OR LOWER(COALESCE(p.notes, '')) LIKE ?
                    )
                    """);
            for (int i = 0; i < 4; i++) {
                params.add(like);
            }
        }
        sql.append(" ORDER BY p.paid_at DESC, p.id DESC LIMIT ?");
        params.add(Math.max(1, limit));

        List<PaymentEntry> entries = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(mapEntry(rs));
                }
            }
        }
        return entries;
    }

    public Optional<PaymentEntry> findById(long paymentId) throws SQLException {
        String sql = BASE_ENTRY_SELECT + " WHERE p.id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, paymentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapEntry(rs)) : Optional.empty();
            }
        }
    }

    public Optional<PaymentEntry> findByReceiptNo(String receiptNo) throws SQLException {
        if (receiptNo == null || receiptNo.isBlank()) {
            return Optional.empty();
        }
        String sql = BASE_ENTRY_SELECT + " WHERE UPPER(p.receipt_no) = UPPER(?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, receiptNo.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapEntry(rs)) : Optional.empty();
            }
        }
    }

    public Payment create(Payment payment) throws SQLException {
        Objects.requireNonNull(payment, "payment must not be null");
        String sql = """
                INSERT INTO payments (
                    branch_id, student_id, group_id, amount_azn, payment_method, billing_month, receipt_no, notes
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, payment.branchId());
            ps.setLong(2, payment.studentId());
            if (payment.groupId() != null) {
                ps.setLong(3, payment.groupId());
            } else {
                ps.setNull(3, Types.INTEGER);
            }
            ps.setDouble(4, payment.amountAzn());
            ps.setString(5, payment.method().name());
            ps.setString(6, payment.billingMonth());
            ps.setString(7, payment.receiptNo());
            ps.setString(8, payment.notes());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return new Payment(
                            id, payment.branchId(), payment.studentId(), payment.groupId(),
                            payment.amountAzn(), payment.method(), payment.billingMonth(),
                            payment.receiptNo(), payment.notes()
                    );
                }
            }
            throw new SQLException("Failed to retrieve generated payment ID");
        }
    }

    public Optional<TuitionQuote> computeTuitionQuote(long studentId, long groupId, String billingMonth)
            throws SQLException {
        String sql = """
                SELECT s.id AS student_id, s.full_name AS student_name, s.monthly_discount_pct,
                       g.id AS group_id, g.name AS group_name, g.monthly_fee_azn,
                       COALESCE((
                           SELECT SUM(p.amount_azn)
                           FROM payments p
                           WHERE p.student_id = s.id AND p.group_id = g.id AND p.billing_month = ?
                       ), 0.0) AS already_paid
                FROM students s
                JOIN study_groups g ON g.id = ?
                WHERE s.id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, billingMonth);
            ps.setLong(2, groupId);
            ps.setLong(3, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(TuitionQuote.calculate(
                        rs.getLong("student_id"),
                        rs.getString("student_name"),
                        rs.getLong("group_id"),
                        rs.getString("group_name"),
                        billingMonth,
                        rs.getDouble("monthly_fee_azn"),
                        rs.getDouble("monthly_discount_pct"),
                        rs.getDouble("already_paid")
                ));
            }
        }
    }

    public MonthlyRevenueSummary summarizeMonth(long branchId, String billingMonth) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*) AS cnt,
                       COALESCE(SUM(amount_azn), 0.0) AS total_azn,
                       COALESCE(SUM(CASE WHEN payment_method = 'CASH' THEN amount_azn ELSE 0.0 END), 0.0) AS cash_azn,
                       COALESCE(SUM(CASE WHEN payment_method = 'CARD' THEN amount_azn ELSE 0.0 END), 0.0) AS card_azn,
                       COALESCE(SUM(CASE WHEN payment_method = 'BANK_TRANSFER' THEN amount_azn ELSE 0.0 END), 0.0) AS bank_azn
                FROM payments
                WHERE branch_id = ?
                """);
        boolean filterMonth = billingMonth != null && !billingMonth.isBlank();
        if (filterMonth) {
            sql.append(" AND billing_month = ?");
        }

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            ps.setLong(1, branchId);
            if (filterMonth) {
                ps.setString(2, billingMonth.trim());
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new MonthlyRevenueSummary(
                            filterMonth ? billingMonth.trim() : "ALL",
                            rs.getInt("cnt"),
                            round2(rs.getDouble("total_azn")),
                            round2(rs.getDouble("cash_azn")),
                            round2(rs.getDouble("card_azn")),
                            round2(rs.getDouble("bank_azn"))
                    );
                }
            }
        }
        return new MonthlyRevenueSummary(filterMonth ? billingMonth.trim() : "ALL", 0, 0.0, 0.0, 0.0, 0.0);
    }

    public int nextReceiptSequence(String receiptPrefix) throws SQLException {
        String sql = "SELECT receipt_no FROM payments WHERE receipt_no LIKE ?";
        int maxSeq = 0;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, receiptPrefix + "%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String rcp = rs.getString("receipt_no");
                    if (rcp != null && rcp.length() > receiptPrefix.length()) {
                        String suffix = rcp.substring(receiptPrefix.length());
                        try {
                            maxSeq = Math.max(maxSeq, Integer.parseInt(suffix));
                        } catch (NumberFormatException ignored) {
                            // Ignore non-numeric custom suffixes
                        }
                    }
                }
            }
        }
        return maxSeq + 1;
    }

    public List<String> listDistinctBillingMonths(long branchId) throws SQLException {
        String sql = "SELECT DISTINCT billing_month FROM payments WHERE branch_id = ? ORDER BY billing_month DESC";
        List<String> months = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    months.add(rs.getString("billing_month"));
                }
            }
        }
        return months;
    }

    private PaymentEntry mapEntry(ResultSet rs) throws SQLException {
        long rawGroupId = rs.getLong("group_id");
        Long groupId = rs.wasNull() ? null : rawGroupId;
        return new PaymentEntry(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getString("branch_name"),
                rs.getLong("student_id"),
                rs.getString("student_name"),
                rs.getString("parent_name"),
                rs.getString("parent_phone"),
                groupId,
                rs.getString("group_name"),
                round2(rs.getDouble("amount_azn")),
                PaymentMethod.valueOf(rs.getString("payment_method")),
                rs.getString("billing_month"),
                rs.getString("receipt_no"),
                rs.getString("notes"),
                rs.getString("paid_at")
        );
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
