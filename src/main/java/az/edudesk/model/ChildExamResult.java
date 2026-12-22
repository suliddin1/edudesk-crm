package az.edudesk.model;

/**
 * Exam result entry for a student in the Parent Portal, including group average comparison and ECTS grade.
 */
public record ChildExamResult(
        long examId,
        String examTitle,
        String examDate,
        String groupName,
        double score,
        double maxScore,
        double percentage,
        double groupAveragePct,
        String remarks
) {
    public ChildExamResult {
        if (examTitle == null || examTitle.isBlank()) {
            throw new IllegalArgumentException("examTitle must not be blank");
        }
        if (maxScore <= 0.0) {
            throw new IllegalArgumentException("maxScore must be positive");
        }
    }

    public String letterGrade() {
        if (percentage >= 91.0) {
            return "A";
        }
        if (percentage >= 81.0) {
            return "B";
        }
        if (percentage >= 71.0) {
            return "C";
        }
        if (percentage >= 61.0) {
            return "D";
        }
        if (percentage >= 51.0) {
            return "E";
        }
        return "F";
    }
}
