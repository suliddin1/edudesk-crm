package az.edudesk.model;

import java.util.Objects;
import java.util.UUID;

/**
 * Student profile including parent contact, discount percentage, and unique QR attendance token.
 */
public record Student(
        long id,
        long branchId,
        Long userId,
        String fullName,
        String birthDate,
        String phone,
        String parentName,
        String parentPhone,
        String qrToken,
        StudentStatus status,
        double monthlyDiscountPct,
        String notes
) {
    public Student {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Student fullName must not be blank");
        }
        if (parentPhone == null || parentPhone.isBlank()) {
            throw new IllegalArgumentException("Student parentPhone must not be blank");
        }
        if (monthlyDiscountPct < 0.0 || monthlyDiscountPct > 100.0) {
            throw new IllegalArgumentException("monthlyDiscountPct must be between 0 and 100");
        }
        qrToken = (qrToken == null || qrToken.isBlank()) ? generateQrToken() : qrToken.trim();
        status = Objects.requireNonNullElse(status, StudentStatus.ACTIVE);
    }

    public static String generateQrToken() {
        return "ED-STU-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    public double applyDiscount(double baseFeeAzn) {
        if (baseFeeAzn < 0) {
            throw new IllegalArgumentException("baseFeeAzn must be non-negative");
        }
        return Math.round(baseFeeAzn * (1.0 - monthlyDiscountPct / 100.0) * 100.0) / 100.0;
    }
}
