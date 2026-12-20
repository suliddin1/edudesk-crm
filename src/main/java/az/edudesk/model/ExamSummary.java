package az.edudesk.model;

import java.util.Objects;

/**
 * Aggregated exam summary including group/subject metadata and grading statistics.
 */
public record ExamSummary(
        Exam exam,
        String groupName,
        String subjectName,
        int gradedCount,
        int enrolledCount,
        double averageScore,
        double highestScore
) {
    public ExamSummary {
        Objects.requireNonNull(exam, "exam must not be null");
        if (groupName == null || groupName.isBlank()) {
            throw new IllegalArgumentException("groupName must not be blank");
        }
        if (subjectName == null || subjectName.isBlank()) {
            throw new IllegalArgumentException("subjectName must not be blank");
        }
    }

    public double averagePct() {
        if (gradedCount == 0 || exam.maxScore() <= 0.0) {
            return 0.0;
        }
        return Math.round((averageScore / exam.maxScore()) * 1000.0) / 10.0;
    }
}
