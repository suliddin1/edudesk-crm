package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.MonthlyRevenueSummary;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;
import az.edudesk.model.TuitionQuote;
import az.edudesk.repository.PaymentRepository;
import az.edudesk.repository.StudentRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import az.edudesk.util.ReceiptFormatter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaymentServiceTest {

    private AuthService authService;
    private PaymentService paymentService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("payment_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        paymentService = new PaymentService(
                new PaymentRepository(db), new StudentRepository(db), sessionManager
        );
    }

    @Test
    void adminRecordsPartialAndFinalPaymentsWithSequentialReceiptsAndHtmlExport(@TempDir Path tempDir) throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(paymentService.canRecordPayments());

        // Student #3 (Tural) has 5% discount on IELTS group (180 AZN) -> 171.00 AZN net
        YearMonth dec = YearMonth.of(2026, 12);
        TuitionQuote before = paymentService.calculateTuitionQuote(3L, 2L, dec).orElseThrow();
        assertEquals(171.0, before.netMonthlyFeeAzn());
        assertEquals(171.0, before.remainingDueAzn());

        PaymentEntry partial = paymentService.recordPayment(
                3L, 2L, 100.0, PaymentMethod.BANK_TRANSFER, dec, "İlkin ödəniş"
        );
        assertEquals("ED-RCP-202612-003", partial.receiptNo());
        assertEquals("Tural Babayev", partial.studentName());

        TuitionQuote mid = paymentService.calculateTuitionQuote(3L, 2L, dec).orElseThrow();
        assertEquals(100.0, mid.alreadyPaidAzn());
        assertEquals(71.0, mid.remainingDueAzn());
        assertFalse(mid.isFullyPaid());

        PaymentEntry finalPay = paymentService.recordPayment(
                3L, 2L, 71.0, PaymentMethod.CASH, dec, "Qalıq məbləğ"
        );
        assertEquals("ED-RCP-202612-004", finalPay.receiptNo());

        TuitionQuote after = paymentService.calculateTuitionQuote(3L, 2L, dec).orElseThrow();
        assertEquals(0.0, after.remainingDueAzn());
        assertTrue(after.isFullyPaid());

        MonthlyRevenueSummary summary = paymentService.getMonthlySummary("2026-12");
        assertEquals(4, summary.paymentCount());
        assertEquals(703.0, summary.totalAzn());
        assertEquals(100.0, summary.bankTransferAzn());

        // Verify branded plain text & HTML receipt generation
        String textReceipt = ReceiptFormatter.formatPlainText(finalPay);
        assertTrue(textReceipt.contains("ED-RCP-202612-004"));
        assertTrue(textReceipt.contains("71.00 AZN"));

        Path htmlOut = tempDir.resolve("receipt-004.html");
        paymentService.exportReceiptHtml(finalPay.id(), htmlOut);
        String html = Files.readString(htmlOut, StandardCharsets.UTF_8);
        assertTrue(html.contains("ED-RCP-202612-004"));
        assertTrue(html.contains("Tural Babayev"));
        assertTrue(html.contains("@media print"));
    }

    @Test
    void enforcesRbacAndValidatesAmount() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertFalse(paymentService.canRecordPayments());
        assertThrows(SecurityException.class, () -> paymentService.recordPayment(
                1L, 1L, 100.0, PaymentMethod.CASH, YearMonth.of(2027, 1), ""
        ));

        authService.login("admin@edudesk.az", "admin123");
        assertThrows(IllegalArgumentException.class, () -> paymentService.recordPayment(
                1L, 1L, -50.0, PaymentMethod.CASH, YearMonth.of(2027, 1), ""
        ));
    }
}
