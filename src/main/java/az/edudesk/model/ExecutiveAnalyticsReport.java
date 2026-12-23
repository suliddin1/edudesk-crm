package az.edudesk.model;

import java.util.List;
import java.util.Map;

/**
 * Comprehensive executive analytics snapshot combining financial P&L, attendance trends,
 * academic exam averages, CRM conversion funnel, and per-group performance for a branch.
 */
public record ExecutiveAnalyticsReport(
        long branchId,
        String branchName,
        String billingMonth,
        int activeStudents,
        int activeGroups,
        int activeTeachers,
        double monthlyRevenueAzn,
        double monthlyExpensesAzn,
        double netProfitAzn,
        double profitMarginPct,
        double attendanceRatePct,
        double averageExamPct,
        int totalLeads,
        int enrolledLeads,
        double crmConversionPct,
        List<MonthlyFinancialPoint> financialTrend,
        Map<String, Double> attendanceTrendByMonth,
        Map<String, Integer> leadStageCounts,
        List<GroupPerformanceRow> groupPerformance
) {
}
