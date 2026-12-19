package az.edudesk.model;

/**
 * Monthly branch cashflow (Kassa) summary combining tuition inflows, teacher payroll, and operating expenses.
 */
public record CashflowReport(
        String billingMonth,
        double tuitionRevenueAzn,
        double payrollPaidAzn,
        double payrollPendingAzn,
        double operatingExpensesAzn,
        double netCashflowAzn,
        double projectedNetProfitAzn
) {
    public static CashflowReport compute(
            String billingMonth,
            double tuitionRevenueAzn,
            double payrollPaidAzn,
            double payrollPendingAzn,
            double operatingExpensesAzn
    ) {
        double rev = round2(Math.max(0.0, tuitionRevenueAzn));
        double paidPayroll = round2(Math.max(0.0, payrollPaidAzn));
        double pendingPayroll = round2(Math.max(0.0, payrollPendingAzn));
        double opex = round2(Math.max(0.0, operatingExpensesAzn));
        double netCash = round2(rev - paidPayroll - opex);
        double projected = round2(rev - paidPayroll - pendingPayroll - opex);
        return new CashflowReport(billingMonth, rev, paidPayroll, pendingPayroll, opex, netCash, projected);
    }

    public double totalOutflowPaidAzn() {
        return round2(payrollPaidAzn + operatingExpensesAzn);
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
