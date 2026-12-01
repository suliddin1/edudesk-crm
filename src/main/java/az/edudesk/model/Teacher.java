package az.edudesk.model;

import java.util.Objects;

/**
 * Teacher profile with specialization and payroll calculation configuration.
 */
public record Teacher(
        long id,
        long branchId,
        Long userId,
        String fullName,
        String phone,
        String email,
        String specialization,
        SalaryType salaryType,
        double salaryRate,
        boolean active
) {
    public Teacher {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Teacher fullName must not be blank");
        }
        if (phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("Teacher phone must not be blank");
        }
        if (salaryRate < 0.0) {
            throw new IllegalArgumentException("salaryRate must be non-negative");
        }
        salaryType = Objects.requireNonNullElse(salaryType, SalaryType.FIXED);
    }
}
