package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.MonthlyRevenueSummary;
import az.edudesk.model.Payment;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;
import az.edudesk.model.TuitionQuote;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentRepositoryTest {

    private PaymentRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("payment_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new PaymentRepository(db);
    }

    @Test
    void queriesSeededPaymentsFiltersByMethodAndSummarizesRevenue() throws Exception {
        List<PaymentEntry> all = repository.findByBranch(1L, "2026-12", null, null, 50);
        assertEquals(2, all.size());

        List<PaymentEntry> cardOnly = repository.findByBranch(1L, "2026-12", PaymentMethod.CARD, "Murad", 50);
        assertEquals(1, cardOnly.size());
        assertEquals("ED-RCP-202612-001", cardOnly.get(0).receiptNo());

        MonthlyRevenueSummary summary = repository.summarizeMonth(1L, "2026-12");
        assertEquals(2, summary.paymentCount());
        assertEquals(532.0, summary.totalAzn());
        assertEquals(280.0, summary.cashAzn());
        assertEquals(252.0, summary.cardAzn());
        assertEquals(0.0, summary.bankTransferAzn());
    }

    @Test
    void computesDiscountedTuitionQuotesAndCreatesSequentialReceipts() throws Exception {
        // Student #1 (Murad) has 10% discount on 280 AZN = 252 AZN, already paid 252 AZN for 2026-12
        TuitionQuote decQuote = repository.computeTuitionQuote(1L, 1L, "2026-12").orElseThrow();
        assertEquals(280.0, decQuote.baseMonthlyFeeAzn());
        assertEquals(10.0, decQuote.discountPct());
        assertEquals(252.0, decQuote.netMonthlyFeeAzn());
        assertEquals(252.0, decQuote.alreadyPaidAzn());
        assertEquals(0.0, decQuote.remainingDueAzn());
        assertTrue(decQuote.isFullyPaid());

        // For 2027-01, Murad owes 252 AZN
        TuitionQuote janQuote = repository.computeTuitionQuote(1L, 1L, "2027-01").orElseThrow();
        assertEquals(252.0, janQuote.remainingDueAzn());
        assertFalse(janQuote.isFullyPaid());

        assertEquals(3, repository.nextReceiptSequence("ED-RCP-202612-"));

        Payment created = repository.create(new Payment(
                0L, 1L, 3L, 2L, 171.0, PaymentMethod.BANK_TRANSFER,
                "2026-12", "ED-RCP-202612-003", "Bank köçürməsi"
        ));
        assertTrue(created.id() > 0);
        PaymentEntry loaded = repository.findByReceiptNo("ed-rcp-202612-003").orElseThrow();
        assertEquals("Tural Babayev", loaded.studentName());
        assertEquals(171.0, loaded.amountAzn());
        assertEquals(4, repository.nextReceiptSequence("ED-RCP-202612-"));
    }
}
