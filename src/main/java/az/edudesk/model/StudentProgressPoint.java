package az.edudesk.model;

/**
 * Single chronological data point comparing a student's exam percentage against the group average.
 */
public record StudentProgressPoint(
        long examId,
        String examTitle,
        String examDate,
        String groupName,
        double studentScore,
        double maxScore,
        double studentPct,
        double groupAveragePct
) {
    public StudentProgressPoint {
        if (examTitle == null || examTitle.isBlank()) {
            throw new IllegalArgumentException("examTitle must not be blank");
        }
        if (examDate == null || examDate.isBlank()) {
            throw new IllegalArgumentException("examDate must not be blank");
        }
        if (maxScore <= 0.0) {
            throw new IllegalArgumentException("maxScore must be positive");
        }
    }

    public double deltaFromGroupAvgPct() {
        return Math.round((studentPct - groupAveragePct) * 10.0) / 10.0;
    }
}
