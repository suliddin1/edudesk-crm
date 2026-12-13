package az.edudesk.model;

/**
 * Academic subject or course track offered within a branch.
 */
public record Subject(
        long id,
        long branchId,
        String name,
        String description,
        double monthlyFeeAzn
) {
    public Subject {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Subject name must not be blank");
        }
        if (monthlyFeeAzn < 0.0) {
            throw new IllegalArgumentException("monthlyFeeAzn must be non-negative");
        }
    }
}
