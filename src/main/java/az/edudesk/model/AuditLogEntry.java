package az.edudesk.model;

/**
 * Immutable operational audit log entry capturing administrative and security-sensitive events.
 */
public record AuditLogEntry(
        long id,
        long branchId,
        Long actorUserId,
        String actorName,
        String actorRole,
        String action,
        String entityType,
        String entityId,
        String details,
        String createdAt
) {
}
