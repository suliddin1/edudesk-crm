package az.edudesk.model;

/**
 * Single billing month financial summary (revenue, operating expenses, and net profit in AZN).
 */
public record MonthlyFinancialPoint(
        String billingMonth,
        double revenueAzn,
        double expensesAzn,
        double netProfitAzn
) {
}
