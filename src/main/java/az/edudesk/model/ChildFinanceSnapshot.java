package az.edudesk.model;

import java.util.List;

/**
 * Parent-facing financial summary for a child: monthly due vs paid vs remaining debt plus payment history.
 */
public record ChildFinanceSnapshot(
        long studentId,
        String billingMonth,
        double totalPaidAllTimeAzn,
        double monthlyNetDueAzn,
        double monthlyPaidAzn,
        double monthlyRemainingDebtAzn,
        List<PaymentEntry> payments
) {
    public ChildFinanceSnapshot {
        payments = payments == null ? List.of() : List.copyOf(payments);
    }

    public boolean hasDebtForMonth() {
        return monthlyRemainingDebtAzn > 0.009;
    }
}
