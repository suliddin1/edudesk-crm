package az.edudesk.model;

/**
 * Aggregated outbound notification delivery counters for a branch.
 */
public record NotificationStats(
        int totalCount,
        int queuedCount,
        int sentCount,
        int failedCount,
        int whatsappCount,
        int smsCount
) {
}
