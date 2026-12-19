package az.edudesk.model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Computed monthly tuition balance and overdue state for an active student enrollment.
 */
public record StudentDebtRecord(
        long studentId,
        String studentName,
        String parentName,
        String parentPhone,
        long groupId,
        String groupName,
        String billingMonth,
        double baseMonthlyFeeAzn,
        double discountPct,
        double netDueAzn,
        double paidAzn,
        double remainingDebtAzn,
        DebtStatus status,
        int overdueDays
) {
    public StudentDebtRecord {
        if (studentName == null || studentName.isBlank()) {
            throw new IllegalArgumentException("studentName must not be blank");
        }
        if (groupName == null || groupName.isBlank()) {
            throw new IllegalArgumentException("groupName must not be blank");
        }
        if (billingMonth == null || billingMonth.isBlank()) {
            throw new IllegalArgumentException("billingMonth must not be blank");
        }
        Objects.requireNonNull(status, "status must not be null");
        if (overdueDays < 0) {
            throw new IllegalArgumentException("overdueDays cannot be negative");
        }
    }

    public static StudentDebtRecord compute(
            long studentId,
            String studentName,
            String parentName,
            String parentPhone,
            long groupId,
            String groupName,
            YearMonth billingMonth,
            double baseMonthlyFeeAzn,
            double discountPct,
            double paidAzn,
            LocalDate referenceDate,
            int dueDayOfMonth
    ) {
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        Objects.requireNonNull(referenceDate, "referenceDate must not be null");

        double safeBase = round2(Math.max(0.0, baseMonthlyFeeAzn));
        double safeDiscount = round2(Math.max(0.0, Math.min(100.0, discountPct)));
        double netDue = round2(safeBase * (1.0 - safeDiscount / 100.0));
        double safePaid = round2(Math.max(0.0, paidAzn));
        double remaining = round2(Math.max(0.0, netDue - safePaid));

        int clampedDueDay = Math.max(1, Math.min(dueDayOfMonth, billingMonth.lengthOfMonth()));
        LocalDate dueDate = billingMonth.atDay(clampedDueDay);

        DebtStatus status;
        int overdueDays = 0;
        if (remaining <= 0.009) {
            status = DebtStatus.PAID;
        } else if (referenceDate.isAfter(dueDate)) {
            status = DebtStatus.OVERDUE;
            overdueDays = (int) ChronoUnit.DAYS.between(dueDate, referenceDate);
        } else if (safePaid > 0.009) {
            status = DebtStatus.PARTIAL;
        } else {
            status = DebtStatus.UNPAID;
        }

        return new StudentDebtRecord(
                studentId,
                studentName,
                parentName,
                parentPhone,
                groupId,
                groupName,
                billingMonth.toString(),
                safeBase,
                safeDiscount,
                netDue,
                safePaid,
                remaining,
                status,
                overdueDays
        );
    }

    public boolean hasDebt() {
        return remainingDebtAzn > 0.009;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
