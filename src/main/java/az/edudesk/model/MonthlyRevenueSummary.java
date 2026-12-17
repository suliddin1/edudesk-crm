package az.edudesk.model;

/**
 * Branch-level tuition revenue breakdown for a billing month across payment methods.
 */
public record MonthlyRevenueSummary(
        String billingMonth,
        int paymentCount,
        double totalAzn,
        double cashAzn,
        double cardAzn,
        double bankTransferAzn
) {
    public MonthlyRevenueSummary {
        if (paymentCount < 0) {
            throw new IllegalArgumentException("paymentCount cannot be negative");
        }
    }
}
