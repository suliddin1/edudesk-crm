package az.edudesk.model;

/**
 * Single direct message inside a parent-teacher-admin conversation thread.
 */
public record MessageThreadItem(
        long id,
        long branchId,
        long senderUserId,
        String senderName,
        long receiverUserId,
        String receiverName,
        String body,
        boolean read,
        String sentAt
) {
    public MessageThreadItem {
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Message body must not be blank");
        }
    }
}
