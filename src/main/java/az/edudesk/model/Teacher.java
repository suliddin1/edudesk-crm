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
        if (salaryType == SalaryType.PERCENTAGE && salaryRate > 100.0) {
            throw new IllegalArgumentException("Percentage salaryRate must not exceed 100");
        }
    }

    public double estimateMonthlyPay(int weeklyLessonSlots, double assignedGroupsMonthlyRevenueAzn) {
        double raw = switch (salaryType) {
            case FIXED -> salaryRate;
            case HOURLY -> salaryRate * Math.max(0, weeklyLessonSlots) * 4.0;
            case PERCENTAGE -> Math.max(0.0, assignedGroupsMonthlyRevenueAzn) * (salaryRate / 100.0);
        };
        return Math.round(raw * 100.0) / 100.0;
    }
}
