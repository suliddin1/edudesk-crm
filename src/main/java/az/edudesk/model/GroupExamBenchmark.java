package az.edudesk.model;

/**
 * Aggregated exam performance benchmark for a study group, including ECTS pass rate (>= 51%).
 */
public record GroupExamBenchmark(
        long groupId,
        String groupName,
        String subjectName,
        int examCount,
        int gradedEntries,
        double averagePct,
        double highestPct,
        double lowestPct,
        double passRatePct
) {
    public GroupExamBenchmark {
        if (groupName == null || groupName.isBlank()) {
            throw new IllegalArgumentException("groupName must not be blank");
        }
        if (subjectName == null || subjectName.isBlank()) {
            throw new IllegalArgumentException("subjectName must not be blank");
        }
    }
}
