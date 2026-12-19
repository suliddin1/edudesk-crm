package az.edudesk.repository;

import az.edudesk.config.BrandConfig;
import az.edudesk.db.DatabaseManager;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.StudentDebtRecord;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * SQLite repository for computing active student enrollment balances per billing month
 * and queueing single or bulk parent payment/debt reminders into {@code notifications}.
 */
public final class DebtRepository {

    public static final String DEBT_REMINDER_TEMPLATE = "PAYMENT_DEBT_REMINDER";

    private final DatabaseManager databaseManager;

    public DebtRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<StudentDebtRecord> findBranchEnrollmentBalances(
            long branchId,
            YearMonth billingMonth,
            LocalDate referenceDate,
            int dueDayOfMonth
    ) throws SQLException {
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        Objects.requireNonNull(referenceDate, "referenceDate must not be null");

        String sql = """
                SELECT s.id AS student_id, s.full_name AS student_name, s.parent_name, s.parent_phone,
                       s.monthly_discount_pct,
                       g.id AS group_id, g.name AS group_name, g.monthly_fee_azn,
                       COALESCE((
                           SELECT SUM(p.amount_azn)
                           FROM payments p
                           WHERE p.student_id = s.id
                             AND p.group_id = g.id
                             AND p.billing_month = ?
                       ), 0.0) AS paid_azn
                FROM group_enrollments ge
                JOIN students s ON s.id = ge.student_id
                JOIN study_groups g ON g.id = ge.group_id
                WHERE g.branch_id = ?
                  AND ge.is_active = 1
                  AND g.is_active = 1
                  AND s.status = 'ACTIVE'
                ORDER BY s.full_name ASC, g.name ASC
                """;

        List<StudentDebtRecord> records = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, billingMonth.toString());
            ps.setLong(2, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    records.add(StudentDebtRecord.compute(
                            rs.getLong("student_id"),
                            rs.getString("student_name"),
                            rs.getString("parent_name"),
                            rs.getString("parent_phone"),
                            rs.getLong("group_id"),
                            rs.getString("group_name"),
                            billingMonth,
                            rs.getDouble("monthly_fee_azn"),
                            rs.getDouble("monthly_discount_pct"),
                            rs.getDouble("paid_azn"),
                            referenceDate,
                            dueDayOfMonth
                    ));
                }
            }
        }

        records.sort(Comparator.comparingDouble(StudentDebtRecord::remainingDebtAzn).reversed()
                .thenComparing(StudentDebtRecord::studentName));
        return records;
    }

    public int queueDebtReminders(
            long branchId,
            List<StudentDebtRecord> debtors,
            NotificationChannel channel
    ) throws SQLException {
        Objects.requireNonNull(channel, "channel must not be null");
        if (debtors == null || debtors.isEmpty()) {
            return 0;
        }

        String sql = """
                INSERT INTO notifications (
                    branch_id, recipient_phone, recipient_name, channel, template_code, message_body, status
                ) VALUES (?, ?, ?, ?, ?, ?, 'QUEUED')
                """;
        int queued = 0;
        try (Connection conn = databaseManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (StudentDebtRecord debt : debtors) {
                    if (debt == null || !debt.hasDebt()) {
                        continue;
                    }
                    String phone = debt.parentPhone();
                    if (phone == null || phone.isBlank()) {
                        continue;
                    }
                    ps.setLong(1, branchId);
                    ps.setString(2, phone.trim());
                    ps.setString(3, debt.parentName() != null ? debt.parentName() : debt.studentName());
                    ps.setString(4, channel.name());
                    ps.setString(5, DEBT_REMINDER_TEMPLATE);
                    ps.setString(6, buildReminderMessage(debt));
                    ps.addBatch();
                    queued++;
                }
                if (queued > 0) {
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
        return queued;
    }

    public static String buildReminderMessage(StudentDebtRecord debt) {
        BrandConfig brand = BrandConfig.get();
        String overduePart = debt.overdueDays() > 0
                ? " (" + debt.overdueDays() + " gün gecikmə)"
                : "";
        return "Hörmətli valideyn, " + debt.studentName() + " üçün " + debt.billingMonth()
                + " ayı (" + debt.groupName() + ") üzrə "
                + brand.formatMoney(debt.remainingDebtAzn()) + " qalıq ödəniş mövcuddur"
                + overduePart + ". — " + brand.getAppName();
    }
}
