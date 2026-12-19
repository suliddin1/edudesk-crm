package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.CashflowReport;
import az.edudesk.model.Expense;
import az.edudesk.model.ExpenseCategory;
import az.edudesk.model.PayrollEntry;
import az.edudesk.model.PayrollStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PayrollAndExpenseRepositoryTest {

    private PayrollAndExpenseRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("payroll_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new PayrollAndExpenseRepository(db);
    }

    @Test
    void computesTeacherPayrollSyncsPendingRowsAndMarksPaid() throws Exception {
        // Seeded 2026-12: Aynur (PERCENTAGE 40% of 532 AZN = 212.80), Elvin (FIXED 1400.00)
        var drivers = repository.computeTeacherPayDrivers(1L, "2026-12");
        assertEquals(2, drivers.size());
        assertEquals("Aynur Əliyeva", drivers.get(0).teacherName());
        assertEquals(532.0, drivers.get(0).attributedRevenueAzn());
        assertEquals(212.8, drivers.get(0).computedBasePayAzn());

        assertEquals("Elvin Quliyev", drivers.get(1).teacherName());
        assertEquals(1400.0, drivers.get(1).computedBasePayAzn());

        assertEquals(2, repository.syncPendingPayroll(1L, "2026-12", drivers));

        List<PayrollEntry> rows = repository.findPayrollByMonth(1L, "2026-12");
        assertEquals(2, rows.size());
        PayrollEntry aynur = rows.get(0);
        assertTrue(repository.updateBonus(aynur.id(), 50.0));
        assertTrue(repository.markPayrollPaid(aynur.id()));
        // Paid rows cannot have bonus modified afterward
        assertFalse(repository.updateBonus(aynur.id(), 100.0));

        List<PayrollEntry> refreshed = repository.findPayrollByMonth(1L, "2026-12");
        assertEquals(PayrollStatus.PAID, refreshed.get(0).status());
        assertEquals(262.8, refreshed.get(0).totalAzn());
        assertEquals(PayrollStatus.PENDING, refreshed.get(1).status());
    }

    @Test
    void managesExpensesAndComputesMonthlyCashflowReport() throws Exception {
        // Seeded 2026-12 expenses: 650 (RENT) + 95 (UTILITIES) = 745 AZN; revenue = 532 AZN
        List<Expense> seeded = repository.findExpenses(1L, "2026-12", null);
        assertEquals(2, seeded.size());

        Expense created = repository.createExpense(new Expense(
                0L, 1L, ExpenseCategory.MARKETING, "Instagram reklam kampaniyası",
                120.0, "2026-12-10", "2026-12", "Dekabr lead kampaniyası"
        ));
        assertTrue(created.id() > 0);
        assertEquals(1, repository.findExpenses(1L, "2026-12", ExpenseCategory.MARKETING).size());

        CashflowReport report = repository.buildCashflowReport(1L, "2026-12");
        assertEquals(532.0, report.tuitionRevenueAzn());
        assertEquals(865.0, report.operatingExpensesAzn());
        assertEquals(-333.0, report.netCashflowAzn());

        assertTrue(repository.deleteExpense(created.id(), 1L));
        assertEquals(745.0, repository.buildCashflowReport(1L, "2026-12").operatingExpensesAzn());
    }
}
