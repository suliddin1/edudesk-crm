package az.edudesk.model;

/**
 * Ranked student entry on the exam performance leaderboard.
 */
public record LeaderboardEntry(
        int rank,
        long studentId,
        String studentName,
        String qrToken,
        String groupName,
        int examsTaken,
        double averagePct,
        double bestPct,
        double trendDeltaPct
) {
    public LeaderboardEntry {
        if (rank <= 0) {
            throw new IllegalArgumentException("rank must be positive");
        }
        if (studentName == null || studentName.isBlank()) {
            throw new IllegalArgumentException("studentName must not be blank");
        }
        if (examsTaken <= 0) {
            throw new IllegalArgumentException("examsTaken must be positive");
        }
    }

    public String letterGrade() {
        if (averagePct >= 91.0) {
            return "A";
        }
        if (averagePct >= 81.0) {
            return "B";
        }
        if (averagePct >= 71.0) {
            return "C";
        }
        if (averagePct >= 61.0) {
            return "D";
        }
        if (averagePct >= 51.0) {
            return "E";
        }
        return "F";
    }
}
