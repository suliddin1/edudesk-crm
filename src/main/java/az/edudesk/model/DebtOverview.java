package az.edudesk.model;

import java.util.List;

/**
 * Branch-level monthly debt and collection overview computed across active enrollments.
 */
public record DebtOverview(
        String billingMonth,
        int totalEnrollments,
        int debtorCount,
        int overdueCount,
        double expectedRevenueAzn,
        double collectedAzn,
        double totalOutstandingDebtAzn
) {
    public static DebtOverview fromRecords(String billingMonth, List<StudentDebtRecord> records) {
        int total = records != null ? records.size() : 0;
        int debtors = 0;
        int overdue = 0;
        double expected = 0.0;
        double collected = 0.0;
        double outstanding = 0.0;

        if (records != null) {
            for (StudentDebtRecord r : records) {
                expected += r.netDueAzn();
                collected += Math.min(r.netDueAzn(), r.paidAzn());
                outstanding += r.remainingDebtAzn();
                if (r.hasDebt()) {
                    debtors++;
                }
                if (r.status() == DebtStatus.OVERDUE) {
                    overdue++;
                }
            }
        }
        return new DebtOverview(
                billingMonth,
                total,
                debtors,
                overdue,
                round2(expected),
                round2(collected),
                round2(outstanding)
        );
    }

    public double collectionRatePct() {
        if (expectedRevenueAzn <= 0.0) {
            return 100.0;
        }
        return Math.round((collectedAzn * 1000.0) / expectedRevenueAzn) / 10.0;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
