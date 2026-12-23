package az.edudesk.util;

import az.edudesk.config.BrandConfig;
import az.edudesk.model.ExecutiveAnalyticsReport;
import az.edudesk.model.GroupPerformanceRow;
import az.edudesk.model.MonthlyFinancialPoint;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Zero-dependency exporter producing UTF-8 BOM CSV spreadsheets and branded, print-to-PDF ready
 * HTML executive analytics reports for branch leadership.
 */
public final class ExecutiveReportExporter {

    private ExecutiveReportExporter() {
    }

    public static String formatExecutiveCsv(ExecutiveAnalyticsReport report) {
        Objects.requireNonNull(report, "report must not be null");
        StringBuilder sb = new StringBuilder();
        sb.append("Section,Metric,Value\n");
        sb.append("Summary,Branch,").append(csvCell(report.branchName())).append('\n');
        sb.append("Summary,Billing Month,").append(csvCell(report.billingMonth())).append('\n');
        sb.append("Summary,Active Students,").append(report.activeStudents()).append('\n');
        sb.append("Summary,Active Groups,").append(report.activeGroups()).append('\n');
        sb.append("Summary,Active Teachers,").append(report.activeTeachers()).append('\n');
        sb.append("Summary,Monthly Revenue (AZN),").append(fmt2(report.monthlyRevenueAzn())).append('\n');
        sb.append("Summary,Monthly Expenses (AZN),").append(fmt2(report.monthlyExpensesAzn())).append('\n');
        sb.append("Summary,Net Profit (AZN),").append(fmt2(report.netProfitAzn())).append('\n');
        sb.append("Summary,Profit Margin (%),").append(fmt1(report.profitMarginPct())).append('\n');
        sb.append("Summary,Attendance Rate (%),").append(fmt1(report.attendanceRatePct())).append('\n');
        sb.append("Summary,Average Exam Score (%),").append(fmt2(report.averageExamPct())).append('\n');
        sb.append("Summary,CRM Total Leads,").append(report.totalLeads()).append('\n');
        sb.append("Summary,CRM Enrolled Leads,").append(report.enrolledLeads()).append('\n');
        sb.append("Summary,CRM Conversion (%),").append(fmt1(report.crmConversionPct())).append('\n');

        sb.append("\nMonthly Financial Trend\n");
        sb.append("Billing Month,Revenue (AZN),Expenses (AZN),Net Profit (AZN)\n");
        for (MonthlyFinancialPoint pt : report.financialTrend()) {
            sb.append(csvCell(pt.billingMonth())).append(',')
                    .append(fmt2(pt.revenueAzn())).append(',')
                    .append(fmt2(pt.expensesAzn())).append(',')
                    .append(fmt2(pt.netProfitAzn())).append('\n');
        }

        sb.append("\nCRM Lead Funnel\n");
        sb.append("Stage,Count\n");
        for (Map.Entry<String, Integer> entry : report.leadStageCounts().entrySet()) {
            sb.append(csvCell(entry.getKey())).append(',').append(entry.getValue()).append('\n');
        }

        sb.append("\nGroup Performance\n");
        sb.append("Group,Subject,Enrolled,Capacity,Occupancy (%),Attendance (%),Avg Exam (%),Monthly Revenue (AZN)\n");
        for (GroupPerformanceRow row : report.groupPerformance()) {
            sb.append(csvCell(row.groupName())).append(',')
                    .append(csvCell(row.subjectName())).append(',')
                    .append(row.enrolledStudents()).append(',')
                    .append(row.maxCapacity()).append(',')
                    .append(fmt1(row.occupancyPct())).append(',')
                    .append(fmt1(row.attendanceRatePct())).append(',')
                    .append(fmt2(row.averageExamPct())).append(',')
                    .append(fmt2(row.monthlyRevenueAzn())).append('\n');
        }
        return sb.toString();
    }

    public static Path exportCsvToFile(ExecutiveAnalyticsReport report, Path outputPath) throws IOException {
        Objects.requireNonNull(outputPath, "outputPath must not be null");
        Files.writeString(outputPath, "\uFEFF" + formatExecutiveCsv(report), StandardCharsets.UTF_8);
        return outputPath;
    }

    public static String formatPrintableHtml(ExecutiveAnalyticsReport report) {
        Objects.requireNonNull(report, "report must not be null");
        BrandConfig brand = BrandConfig.get();
        String primary = escapeHtml(brand.getPrimaryColorHex());

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html lang=\"az\"><head><meta charset=\"UTF-8\">");
        html.append("<title>").append(escapeHtml(brand.getAppName()))
                .append(" — İcraedici Hesabat (").append(escapeHtml(report.billingMonth())).append(")</title>");
        html.append("<style>")
                .append("body{font-family:-apple-system,Segoe UI,Roboto,sans-serif;color:#0F172A;margin:28px;background:#fff;}")
                .append(".header{border-bottom:3px solid ").append(primary).append(";padding-bottom:14px;margin-bottom:20px;display:flex;justify-content:space-between;align-items:flex-end;}")
                .append(".brand{font-size:22px;font-weight:700;color:").append(primary).append(";}")
                .append(".sub{color:#475569;font-size:13px;}")
                .append(".kpi-grid{display:grid;grid-template-columns:repeat(3,1fr);gap:12px;margin-bottom:24px;}")
                .append(".kpi{border:1px solid #E2E8F0;border-radius:8px;padding:12px 14px;background:#F8FAFC;}")
                .append(".kpi-label{font-size:12px;color:#64748B;margin-bottom:4px;}")
                .append(".kpi-val{font-size:20px;font-weight:700;color:#0F172A;}")
                .append("h2{font-size:16px;color:#1E293B;margin:22px 0 8px 0;}")
                .append("table{width:100%;border-collapse:collapse;font-size:13px;margin-bottom:16px;}")
                .append("th,td{border:1px solid #E2E8F0;padding:8px 10px;text-align:left;}")
                .append("th{background:#F1F5F9;color:#334155;font-weight:600;}")
                .append(".num{text-align:right;font-variant-numeric:tabular-nums;}")
                .append("@media print{body{margin:10mm;} .no-print{display:none;}}")
                .append("</style></head><body>");

        html.append("<div class=\"header\"><div>")
                .append("<div class=\"brand\">").append(escapeHtml(brand.getAppName())).append("</div>")
                .append("<div class=\"sub\">").append(escapeHtml(brand.getTagline())).append("</div>")
                .append("</div><div style=\"text-align:right;\">")
                .append("<div><strong>Filial:</strong> ").append(escapeHtml(report.branchName())).append("</div>")
                .append("<div class=\"sub\">Hesabat dövrü: ").append(escapeHtml(report.billingMonth())).append("</div>")
                .append("</div></div>");

        html.append("<div class=\"kpi-grid\">")
                .append(kpiBox("Aylıq Gəlir", fmt2(report.monthlyRevenueAzn()) + " AZN"))
                .append(kpiBox("Aylıq Xərclər", fmt2(report.monthlyExpensesAzn()) + " AZN"))
                .append(kpiBox("Xalis Mənfəət", fmt2(report.netProfitAzn()) + " AZN (" + fmt1(report.profitMarginPct()) + "%)"))
                .append(kpiBox("Davamiyyət", fmt1(report.attendanceRatePct()) + "%"))
                .append(kpiBox("Orta İmtahan Nəticəsi", fmt2(report.averageExamPct()) + "%"))
                .append(kpiBox("CRM Konversiya", fmt1(report.crmConversionPct()) + "% (" + report.enrolledLeads() + "/" + report.totalLeads() + ")"))
                .append("</div>");

        html.append("<h2>Aylıq Maliyyə Dinamikası (P&amp;L)</h2>");
        html.append("<table><thead><tr><th>Ay</th><th class=\"num\">Gəlir (AZN)</th><th class=\"num\">Xərc (AZN)</th><th class=\"num\">Xalis (AZN)</th></tr></thead><tbody>");
        for (MonthlyFinancialPoint pt : report.financialTrend()) {
            html.append("<tr><td>").append(escapeHtml(pt.billingMonth())).append("</td>")
                    .append("<td class=\"num\">").append(fmt2(pt.revenueAzn())).append("</td>")
                    .append("<td class=\"num\">").append(fmt2(pt.expensesAzn())).append("</td>")
                    .append("<td class=\"num\">").append(fmt2(pt.netProfitAzn())).append("</td></tr>");
        }
        html.append("</tbody></table>");

        html.append("<h2>Qruplar üzrə Performans</h2>");
        html.append("<table><thead><tr><th>Qrup</th><th>Fənn</th><th class=\"num\">Tələbə</th><th class=\"num\">Doluluq</th><th class=\"num\">Davamiyyət</th><th class=\"num\">İmtahan Ort.</th><th class=\"num\">Aylıq Gəlir (AZN)</th></tr></thead><tbody>");
        for (GroupPerformanceRow row : report.groupPerformance()) {
            html.append("<tr><td>").append(escapeHtml(row.groupName())).append("</td>")
                    .append("<td>").append(escapeHtml(row.subjectName())).append("</td>")
                    .append("<td class=\"num\">").append(row.enrolledStudents()).append('/').append(row.maxCapacity()).append("</td>")
                    .append("<td class=\"num\">").append(fmt1(row.occupancyPct())).append("%</td>")
                    .append("<td class=\"num\">").append(fmt1(row.attendanceRatePct())).append("%</td>")
                    .append("<td class=\"num\">").append(fmt2(row.averageExamPct())).append("%</td>")
                    .append("<td class=\"num\">").append(fmt2(row.monthlyRevenueAzn())).append("</td></tr>");
        }
        html.append("</tbody></table>");

        html.append("</body></html>");
        return html.toString();
    }

    public static Path exportHtmlToFile(ExecutiveAnalyticsReport report, Path outputPath) throws IOException {
        Objects.requireNonNull(outputPath, "outputPath must not be null");
        Files.writeString(outputPath, formatPrintableHtml(report), StandardCharsets.UTF_8);
        return outputPath;
    }

    private static String kpiBox(String label, String value) {
        return "<div class=\"kpi\"><div class=\"kpi-label\">" + escapeHtml(label)
                + "</div><div class=\"kpi-val\">" + escapeHtml(value) + "</div></div>";
    }

    private static String fmt1(double val) {
        return String.format(Locale.US, "%.1f", val);
    }

    private static String fmt2(double val) {
        return String.format(Locale.US, "%.2f", val);
    }

    private static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
