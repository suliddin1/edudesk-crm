package az.edudesk.model;

/**
 * Direct message between parent/student and teacher/staff.
 */
public record DirectMessage(
        long id,
        long branchId,
        long senderUserId,
        long receiverUserId,
        String body,
        boolean read
) {
    public DirectMessage {
        if (senderUserId == receiverUserId) {
            throw new IllegalArgumentException("senderUserId and receiverUserId must differ");
        }
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Message body must not be blank");
        }
    }
}
