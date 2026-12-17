package az.edudesk.model;

/**
 * Calculated monthly tuition plan for a student in a group, accounting for student discount
 * and payments already recorded for the target billing month.
 */
public record TuitionQuote(
        long studentId,
        String studentName,
        long groupId,
        String groupName,
        String billingMonth,
        double baseMonthlyFeeAzn,
        double discountPct,
        double netMonthlyFeeAzn,
        double alreadyPaidAzn,
        double remainingDueAzn
) {
    public static TuitionQuote calculate(
            long studentId,
            String studentName,
            long groupId,
            String groupName,
            String billingMonth,
            double baseMonthlyFeeAzn,
            double discountPct,
            double alreadyPaidAzn
    ) {
        double safeBase = Math.max(0.0, baseMonthlyFeeAzn);
        double safeDiscount = Math.max(0.0, Math.min(100.0, discountPct));
        double net = round2(safeBase * (1.0 - safeDiscount / 100.0));
        double paid = round2(Math.max(0.0, alreadyPaidAzn));
        double remaining = round2(Math.max(0.0, net - paid));
        return new TuitionQuote(
                studentId, studentName, groupId, groupName, billingMonth,
                round2(safeBase), round2(safeDiscount), net, paid, remaining
        );
    }

    public boolean isFullyPaid() {
        return remainingDueAzn <= 0.009;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
