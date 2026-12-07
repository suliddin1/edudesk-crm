package az.edudesk.model;

/**
 * Graded student result for an exam or mock test.
 */
public record ExamResult(
        long id,
        long examId,
        long studentId,
        double score,
        double maxScore,
        String remarks
) {
    public ExamResult {
        if (maxScore <= 0.0) {
            throw new IllegalArgumentException("maxScore must be positive");
        }
        if (score < 0.0 || score > maxScore) {
            throw new IllegalArgumentException("score must be between 0 and maxScore");
        }
    }

    public double percentage() {
        return Math.round((score / maxScore) * 10000.0) / 100.0;
    }
}
