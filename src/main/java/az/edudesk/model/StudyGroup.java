package az.edudesk.model;

/**
 * Study group linking a subject, teacher, classroom, capacity limit, and monthly AZN fee.
 */
public record StudyGroup(
        long id,
        long branchId,
        String name,
        long subjectId,
        Long teacherId,
        Long roomId,
        int maxCapacity,
        double monthlyFeeAzn,
        String startDate,
        boolean active
) {
    public StudyGroup {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("StudyGroup name must not be blank");
        }
        if (maxCapacity <= 0) {
            throw new IllegalArgumentException("maxCapacity must be positive");
        }
        if (monthlyFeeAzn < 0.0) {
            throw new IllegalArgumentException("monthlyFeeAzn must be non-negative");
        }
    }
}
