package az.edudesk.service;

import az.edudesk.model.CashflowReport;
import az.edudesk.model.Expense;
import az.edudesk.model.ExpenseCategory;
import az.edudesk.model.PayrollEntry;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.PayrollAndExpenseRepository;
import az.edudesk.security.SessionManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;

/**
 * Branch-scoped service for teacher payroll generation/payouts, operating expense tracking,
 * and monthly cashflow (Kassa) reporting & CSV export.
 */
public final class PayrollAndExpenseService {

    private final PayrollAndExpenseRepository repository;
    private final SessionManager sessionManager;

    public PayrollAndExpenseService(PayrollAndExpenseRepository repository, SessionManager sessionManager) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public boolean canManagePayrollAndExpenses() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public List<PayrollEntry> generateOrRefreshMonthlyPayroll(YearMonth periodMonth) throws SQLException {
        requireFinanceWritePermission();
        Objects.requireNonNull(periodMonth, "periodMonth must not be null");

        long branchId = sessionManager.getActiveBranchId();
        String monthStr = periodMonth.toString();
        var drivers = repository.computeTeacherPayDrivers(branchId, monthStr);
        repository.syncPendingPayroll(branchId, monthStr, drivers);
        return repository.findPayrollByMonth(branchId, monthStr);
    }

    public List<PayrollEntry> listPayroll(YearMonth periodMonth) throws SQLException {
        sessionManager.requireCurrentUser();
        Objects.requireNonNull(periodMonth, "periodMonth must not be null");
        return repository.findPayrollByMonth(sessionManager.getActiveBranchId(), periodMonth.toString());
    }

    public boolean updateBonus(long payrollId, double bonusAzn) throws SQLException {
        requireFinanceWritePermission();
        if (bonusAzn < 0.0 || Double.isNaN(bonusAzn) || Double.isInfinite(bonusAzn)) {
            throw new IllegalArgumentException("Bonus must be a non-negative AZN amount");
        }
        return repository.updateBonus(payrollId, bonusAzn);
    }

    public boolean markPayrollPaid(long payrollId) throws SQLException {
        requireFinanceWritePermission();
        return repository.markPayrollPaid(payrollId);
    }

    public Expense recordExpense(
            ExpenseCategory category,
            String title,
            double amountAzn,
            LocalDate expenseDate,
            String notes
    ) throws SQLException {
        requireFinanceWritePermission();
        Objects.requireNonNull(category, "category must not be null");
        Objects.requireNonNull(expenseDate, "expenseDate must not be null");
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Expense title must not be blank");
        }
        if (amountAzn <= 0.0 || Double.isNaN(amountAzn) || Double.isInfinite(amountAzn)) {
            throw new IllegalArgumentException("Expense amount must be a positive AZN value");
        }

        String billingMonth = YearMonth.from(expenseDate).toString();
        String cleanNotes = (notes == null || notes.isBlank()) ? null : notes.trim();
        return repository.createExpense(new Expense(
                0L,
                sessionManager.getActiveBranchId(),
                category,
                title.trim(),
                amountAzn,
                expenseDate.toString(),
                billingMonth,
                cleanNotes
        ));
    }

    public List<Expense> listExpenses(YearMonth monthFilter, ExpenseCategory categoryFilter) throws SQLException {
        sessionManager.requireCurrentUser();
        return repository.findExpenses(
                sessionManager.getActiveBranchId(),
                monthFilter != null ? monthFilter.toString() : null,
                categoryFilter
        );
    }

    public boolean deleteExpense(long expenseId) throws SQLException {
        requireFinanceWritePermission();
        return repository.deleteExpense(expenseId, sessionManager.getActiveBranchId());
    }

    public CashflowReport getCashflowReport(YearMonth billingMonth) throws SQLException {
        sessionManager.requireCurrentUser();
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        return repository.buildCashflowReport(sessionManager.getActiveBranchId(), billingMonth.toString());
    }

    public Path exportCashflowCsvToFile(YearMonth billingMonth, Path outputPath) throws SQLException, IOException {
        sessionManager.requireCurrentUser();
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        Objects.requireNonNull(outputPath, "outputPath must not be null");

        CashflowReport report = getCashflowReport(billingMonth);
        List<PayrollEntry> payroll = listPayroll(billingMonth);
        List<Expense> expenses = listExpenses(billingMonth, null);

        StringBuilder sb = new StringBuilder();
        sb.append("Section,Item,Category/Model,Status,Amount (AZN),Date/Month\n");
        sb.append("SUMMARY,Tuition Revenue,INFLOW,COLLECTED,")
                .append(String.format("%.2f", report.tuitionRevenueAzn())).append(',').append(report.billingMonth()).append('\n');
        sb.append("SUMMARY,Teacher Payroll Paid,OUTFLOW,PAID,")
                .append(String.format("%.2f", report.payrollPaidAzn())).append(',').append(report.billingMonth()).append('\n');
        sb.append("SUMMARY,Teacher Payroll Pending,LIABILITY,PENDING,")
                .append(String.format("%.2f", report.payrollPendingAzn())).append(',').append(report.billingMonth()).append('\n');
        sb.append("SUMMARY,Operating Expenses,OUTFLOW,PAID,")
                .append(String.format("%.2f", report.operatingExpensesAzn())).append(',').append(report.billingMonth()).append('\n');
        sb.append("SUMMARY,Net Cashflow,NET,REALIZED,")
                .append(String.format("%.2f", report.netCashflowAzn())).append(',').append(report.billingMonth()).append('\n');

        for (PayrollEntry pr : payroll) {
            sb.append("PAYROLL,")
                    .append(csvCell(pr.teacherName())).append(',')
                    .append(pr.salaryType().name()).append(',')
                    .append(pr.status().name()).append(',')
                    .append(String.format("%.2f", pr.totalAzn())).append(',')
                    .append(pr.periodMonth()).append('\n');
        }
        for (Expense ex : expenses) {
            sb.append("EXPENSE,")
                    .append(csvCell(ex.title())).append(',')
                    .append(ex.category().name()).append(',')
                    .append("PAID,")
                    .append(String.format("%.2f", ex.amountAzn())).append(',')
                    .append(ex.expenseDate()).append('\n');
        }

        Files.writeString(outputPath, "\uFEFF" + sb, StandardCharsets.UTF_8);
        return outputPath;
    }

    private void requireFinanceWritePermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can manage payroll and expenses");
        }
    }

    private String csvCell(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
