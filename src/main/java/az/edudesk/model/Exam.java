package az.edudesk.model;

/**
 * Exam or mock test definition assigned to a study group with a maximum score.
 */
public record Exam(
        long id,
        long branchId,
        long groupId,
        String title,
        String examDate,
        double maxScore
) {
    public Exam {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Exam title must not be blank");
        }
        if (examDate == null || examDate.isBlank()) {
            throw new IllegalArgumentException("examDate must not be blank");
        }
        if (maxScore <= 0.0) {
            throw new IllegalArgumentException("maxScore must be positive");
        }
    }
}
