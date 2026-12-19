package az.edudesk.model;

import java.util.Objects;

/**
 * Teacher monthly payroll entry combining persisted payroll amounts with calculation drivers.
 */
public record PayrollEntry(
        long id,
        long branchId,
        long teacherId,
        String teacherName,
        SalaryType salaryType,
        double salaryRate,
        String periodMonth,
        double baseAmountAzn,
        double bonusAzn,
        double totalAzn,
        PayrollStatus status,
        String paidAt,
        int lessonSessions,
        double attributedRevenueAzn
) {
    public PayrollEntry {
        if (teacherName == null || teacherName.isBlank()) {
            throw new IllegalArgumentException("teacherName must not be blank");
        }
        Objects.requireNonNull(salaryType, "salaryType must not be null");
        if (periodMonth == null || periodMonth.isBlank()) {
            throw new IllegalArgumentException("periodMonth must not be blank");
        }
        if (baseAmountAzn < 0.0 || bonusAzn < 0.0 || totalAzn < 0.0) {
            throw new IllegalArgumentException("Payroll amounts cannot be negative");
        }
        Objects.requireNonNull(status, "status must not be null");
    }
}
