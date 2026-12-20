package az.edudesk.model;

/**
 * Single student row inside an exam grading sheet (score may be null if not yet graded).
 */
public record ExamScoreRow(
        long studentId,
        String studentName,
        String qrToken,
        String parentPhone,
        Double score,
        double maxScore,
        String remarks
) {
    public ExamScoreRow {
        if (studentName == null || studentName.isBlank()) {
            throw new IllegalArgumentException("studentName must not be blank");
        }
        if (maxScore <= 0.0) {
            throw new IllegalArgumentException("maxScore must be positive");
        }
        if (score != null && (score < 0.0 || score > maxScore)) {
            throw new IllegalArgumentException("score must be between 0 and maxScore");
        }
    }

    public boolean isGraded() {
        return score != null;
    }

    public Double percentage() {
        if (score == null) {
            return null;
        }
        return Math.round((score / maxScore) * 1000.0) / 10.0;
    }

    public String letterGrade() {
        Double pct = percentage();
        if (pct == null) {
            return "—";
        }
        if (pct >= 91.0) {
            return "A";
        }
        if (pct >= 81.0) {
            return "B";
        }
        if (pct >= 71.0) {
            return "C";
        }
        if (pct >= 61.0) {
            return "D";
        }
        if (pct >= 51.0) {
            return "E";
        }
        return "F";
    }
}
