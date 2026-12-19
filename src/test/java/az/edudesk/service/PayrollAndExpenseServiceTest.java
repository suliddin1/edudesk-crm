package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.CashflowReport;
import az.edudesk.model.Expense;
import az.edudesk.model.ExpenseCategory;
import az.edudesk.model.PayrollEntry;
import az.edudesk.model.PayrollStatus;
import az.edudesk.repository.PayrollAndExpenseRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PayrollAndExpenseServiceTest {

    private AuthService authService;
    private PayrollAndExpenseService service;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("payroll_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        service = new PayrollAndExpenseService(new PayrollAndExpenseRepository(db), sessionManager);
    }

    @Test
    void generatesPayrollPaysTeacherTracksExpensesAndExportsCashflowCsv(@TempDir Path tempDir) throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(service.canManagePayrollAndExpenses());

        YearMonth dec = YearMonth.of(2026, 12);
        List<PayrollEntry> payroll = service.generateOrRefreshMonthlyPayroll(dec);
        assertEquals(2, payroll.size());

        // Give Aynur a 37.20 AZN bonus -> 212.80 + 37.20 = 250.00 AZN, then mark PAID
        PayrollEntry aynur = payroll.get(0);
        assertTrue(service.updateBonus(aynur.id(), 37.20));
        assertTrue(service.markPayrollPaid(aynur.id()));

        // Re-running generation must preserve Aynur's PAID row untouched
        List<PayrollEntry> afterRefresh = service.generateOrRefreshMonthlyPayroll(dec);
        assertEquals(PayrollStatus.PAID, afterRefresh.get(0).status());
        assertEquals(250.0, afterRefresh.get(0).totalAzn());

        // Record an extra expense (55 AZN supplies) -> total operating expenses = 745 + 55 = 800 AZN
        Expense supplies = service.recordExpense(
                ExpenseCategory.SUPPLIES, "Marker və lövhə ləvazimatı", 55.0,
                LocalDate.of(2026, 12, 12), "IT Lab üçün"
        );
        assertTrue(supplies.id() > 0);

        CashflowReport report = service.getCashflowReport(dec);
        assertEquals(532.0, report.tuitionRevenueAzn());
        assertEquals(250.0, report.payrollPaidAzn());
        assertEquals(1400.0, report.payrollPendingAzn());
        assertEquals(800.0, report.operatingExpensesAzn());
        // Net cashflow = 532 - 250 - 800 = -518.00 AZN
        assertEquals(-518.0, report.netCashflowAzn());
        // Projected net profit = 532 - 250 - 1400 - 800 = -1918.00 AZN
        assertEquals(-1918.0, report.projectedNetProfitAzn());

        Path csv = tempDir.resolve("kassa-2026-12.csv");
        service.exportCashflowCsvToFile(dec, csv);
        String content = Files.readString(csv, StandardCharsets.UTF_8);
        assertTrue(content.contains("SUMMARY,Tuition Revenue,INFLOW,COLLECTED,532.00,2026-12"));
        assertTrue(content.contains("PAYROLL,Aynur Əliyeva,PERCENTAGE,PAID,250.00,2026-12"));
        assertTrue(content.contains("EXPENSE,Marker və lövhə ləvazimatı,SUPPLIES,PAID,55.00,2026-12-12"));
    }

    @Test
    void enforcesRbacAndValidatesInputs() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertFalse(service.canManagePayrollAndExpenses());
        assertThrows(SecurityException.class, () -> service.generateOrRefreshMonthlyPayroll(YearMonth.of(2026, 12)));
        assertThrows(SecurityException.class, () -> service.recordExpense(
                ExpenseCategory.OTHER, "Test", 10.0, LocalDate.of(2026, 12, 1), ""
        ));

        authService.login("admin@edudesk.az", "admin123");
        assertThrows(IllegalArgumentException.class, () -> service.updateBonus(1L, -20.0));
        assertThrows(IllegalArgumentException.class, () -> service.recordExpense(
                ExpenseCategory.RENT, "Invalid", 0.0, LocalDate.of(2026, 12, 1), ""
        ));
    }
}
