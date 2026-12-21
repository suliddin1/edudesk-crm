package az.edudesk.model;

/**
 * Marketing channel / lead source conversion analytics row.
 */
public record LeadSourceStat(
        String source,
        int totalLeads,
        int enrolledCount,
        int lostCount
) {
    public LeadSourceStat {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("source must not be blank");
        }
    }

    public int activeCount() {
        return Math.max(0, totalLeads - enrolledCount - lostCount);
    }

    public double conversionRatePct() {
        if (totalLeads <= 0) {
            return 0.0;
        }
        return Math.round((enrolledCount * 1000.0) / totalLeads) / 10.0;
    }
}
