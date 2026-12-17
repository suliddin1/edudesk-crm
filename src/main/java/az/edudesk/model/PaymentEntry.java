package az.edudesk.model;

import java.util.Objects;

/**
 * Joined tuition payment view model used in finance tables and printable receipts.
 */
public record PaymentEntry(
        long id,
        long branchId,
        String branchName,
        long studentId,
        String studentName,
        String parentName,
        String parentPhone,
        Long groupId,
        String groupName,
        double amountAzn,
        PaymentMethod method,
        String billingMonth,
        String receiptNo,
        String notes,
        String paidAt
) {
    public PaymentEntry {
        if (branchName == null || branchName.isBlank()) {
            throw new IllegalArgumentException("branchName must not be blank");
        }
        if (studentName == null || studentName.isBlank()) {
            throw new IllegalArgumentException("studentName must not be blank");
        }
        if (amountAzn <= 0.0) {
            throw new IllegalArgumentException("amountAzn must be positive");
        }
        Objects.requireNonNull(method, "method must not be null");
        if (billingMonth == null || billingMonth.isBlank()) {
            throw new IllegalArgumentException("billingMonth must not be blank");
        }
        if (receiptNo == null || receiptNo.isBlank()) {
            throw new IllegalArgumentException("receiptNo must not be blank");
        }
    }
}
