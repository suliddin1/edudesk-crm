package az.edudesk.service;

import az.edudesk.model.MonthlyRevenueSummary;
import az.edudesk.model.Payment;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;
import az.edudesk.model.Role;
import az.edudesk.model.Student;
import az.edudesk.model.TuitionQuote;
import az.edudesk.model.User;
import az.edudesk.repository.PaymentRepository;
import az.edudesk.repository.StudentRepository;
import az.edudesk.security.SessionManager;
import az.edudesk.util.ReceiptFormatter;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Branch-scoped tuition payment service handling RBAC-gated payment recording in AZN,
 * sequential receipt numbering, monthly tuition plan quotes, revenue summaries, and receipt exports.
 */
public final class PaymentService {

    private final PaymentRepository paymentRepository;
    private final StudentRepository studentRepository;
    private final SessionManager sessionManager;

    public PaymentService(
            PaymentRepository paymentRepository,
            StudentRepository studentRepository,
            SessionManager sessionManager
    ) {
        this.paymentRepository = Objects.requireNonNull(paymentRepository, "paymentRepository must not be null");
        this.studentRepository = Objects.requireNonNull(studentRepository, "studentRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public boolean canRecordPayments() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public List<PaymentEntry> listPayments(
            String billingMonthFilter,
            PaymentMethod methodFilter,
            String searchQuery,
            int limit
    ) throws SQLException {
        sessionManager.requireCurrentUser();
        return paymentRepository.findByBranch(
                sessionManager.getActiveBranchId(),
                billingMonthFilter,
                methodFilter,
                searchQuery,
                limit
        );
    }

    public MonthlyRevenueSummary getMonthlySummary(String billingMonthFilter) throws SQLException {
        sessionManager.requireCurrentUser();
        return paymentRepository.summarizeMonth(sessionManager.getActiveBranchId(), billingMonthFilter);
    }

    public List<String> listAvailableBillingMonths() throws SQLException {
        sessionManager.requireCurrentUser();
        return paymentRepository.listDistinctBillingMonths(sessionManager.getActiveBranchId());
    }

    public Optional<TuitionQuote> calculateTuitionQuote(long studentId, long groupId, YearMonth billingMonth)
            throws SQLException {
        sessionManager.requireCurrentUser();
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        return paymentRepository.computeTuitionQuote(studentId, groupId, billingMonth.toString());
    }

    public PaymentEntry recordPayment(
            long studentId,
            Long groupId,
            double amountAzn,
            PaymentMethod method,
            YearMonth billingMonth,
            String notes
    ) throws SQLException {
        requireFinanceWritePermission();
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        if (amountAzn <= 0.0 || Double.isNaN(amountAzn) || Double.isInfinite(amountAzn)) {
            throw new IllegalArgumentException("Payment amount must be a positive number in AZN");
        }

        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new IllegalArgumentException("Student not found: #" + studentId));

        long activeBranchId = sessionManager.getActiveBranchId();
        if (student.branchId() != activeBranchId) {
            throw new IllegalStateException("Student belongs to another branch");
        }

        String monthStr = billingMonth.toString();
        String monthDigits = String.format("%04d%02d", billingMonth.getYear(), billingMonth.getMonthValue());
        String prefix = "ED-RCP-" + monthDigits + "-";
        int seq = paymentRepository.nextReceiptSequence(prefix);
        String receiptNo = String.format("%s%03d", prefix, seq);

        double roundedAmount = Math.round(amountAzn * 100.0) / 100.0;
        String cleanNotes = (notes == null || notes.isBlank()) ? null : notes.trim();

        Payment saved = paymentRepository.create(new Payment(
                0L, activeBranchId, studentId, groupId, roundedAmount, method, monthStr, receiptNo, cleanNotes
        ));

        return paymentRepository.findById(saved.id())
                .orElseThrow(() -> new SQLException("Newly recorded payment could not be reloaded: #" + saved.id()));
    }

    public Path exportReceiptHtml(long paymentId, Path outputPath) throws SQLException, IOException {
        sessionManager.requireCurrentUser();
        PaymentEntry entry = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new IllegalArgumentException("Payment not found: #" + paymentId));
        return ReceiptFormatter.exportReceiptHtmlToFile(entry, outputPath);
    }

    private void requireFinanceWritePermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can record tuition payments");
        }
    }
}
