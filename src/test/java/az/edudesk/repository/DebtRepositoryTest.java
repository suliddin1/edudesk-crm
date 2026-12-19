package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.DebtOverview;
import az.edudesk.model.DebtStatus;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.Payment;
import az.edudesk.model.PaymentMethod;
import az.edudesk.model.StudentDebtRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebtRepositoryTest {

    private DatabaseManager db;
    private DebtRepository debtRepository;
    private PaymentRepository paymentRepository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        db = DatabaseManager.forFile(tempDir.resolve("debt_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        debtRepository = new DebtRepository(db);
        paymentRepository = new PaymentRepository(db);
    }

    @Test
    void computesOverdueBalancesAndOverviewFromSeededEnrollments() throws Exception {
        // Seeded 2026-12: Murad (252/252 PAID), Ləman (280/280 PAID), Tural (0/171 OVERDUE on Dec 19)
        List<StudentDebtRecord> balances = debtRepository.findBranchEnrollmentBalances(
                1L, YearMonth.of(2026, 12), LocalDate.of(2026, 12, 19), 10
        );
        assertEquals(3, balances.size());

        // Sorted highest debt first -> Tural Babayev is #0
        StudentDebtRecord tural = balances.get(0);
        assertEquals("Tural Babayev", tural.studentName());
        assertEquals(171.0, tural.netDueAzn());
        assertEquals(0.0, tural.paidAzn());
        assertEquals(171.0, tural.remainingDebtAzn());
        assertEquals(DebtStatus.OVERDUE, tural.status());
        assertEquals(9, tural.overdueDays());

        DebtOverview overview = DebtOverview.fromRecords("2026-12", balances);
        assertEquals(3, overview.totalEnrollments());
        assertEquals(1, overview.debtorCount());
        assertEquals(1, overview.overdueCount());
        assertEquals(703.0, overview.expectedRevenueAzn());
        assertEquals(532.0, overview.collectedAzn());
        assertEquals(171.0, overview.totalOutstandingDebtAzn());
        assertEquals(75.7, overview.collectionRatePct());
    }

    @Test
    void detectsPartialPaymentBeforeDueDateAndQueuesDebtReminders() throws Exception {
        // Record partial 71 AZN payment for Tural in 2026-12
        paymentRepository.create(new Payment(
                0L, 1L, 3L, 2L, 71.0, PaymentMethod.CASH, "2026-12", "ED-RCP-202612-003", "Qismən"
        ));

        // On Dec 5 (before day 10 due date), Tural is PARTIAL with 100 AZN left
        List<StudentDebtRecord> early = debtRepository.findBranchEnrollmentBalances(
                1L, YearMonth.of(2026, 12), LocalDate.of(2026, 12, 5), 10
        );
        StudentDebtRecord tural = early.get(0);
        assertEquals(100.0, tural.remainingDebtAzn());
        assertEquals(DebtStatus.PARTIAL, tural.status());
        assertEquals(0, tural.overdueDays());

        int queued = debtRepository.queueDebtReminders(1L, early, NotificationChannel.WHATSAPP);
        assertEquals(1, queued);

        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(
                     "SELECT COUNT(*) FROM notifications WHERE template_code = 'PAYMENT_DEBT_REMINDER'")) {
            assertTrue(rs.next());
            assertEquals(1, rs.getInt(1));
        }
    }
}
