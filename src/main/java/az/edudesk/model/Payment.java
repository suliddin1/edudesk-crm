package az.edudesk.model;

import java.util.Objects;

/**
 * Tuition payment record in AZN with unique receipt number.
 */
public record Payment(
        long id,
        long branchId,
        long studentId,
        Long groupId,
        double amountAzn,
        PaymentMethod method,
        String billingMonth,
        String receiptNo,
        String notes
) {
    public Payment {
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
