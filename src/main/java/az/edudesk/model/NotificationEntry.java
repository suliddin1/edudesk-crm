package az.edudesk.model;

import java.util.Objects;

/**
 * Persisted outbound SMS/WhatsApp/In-App delivery log record including timestamps.
 */
public record NotificationEntry(
        long id,
        long branchId,
        String recipientPhone,
        String recipientName,
        NotificationChannel channel,
        String templateCode,
        String messageBody,
        String status,
        String createdAt,
        String sentAt
) {
    public NotificationEntry {
        if (recipientPhone == null || recipientPhone.isBlank()) {
            throw new IllegalArgumentException("recipientPhone must not be blank");
        }
        Objects.requireNonNull(channel, "channel must not be null");
        if (messageBody == null || messageBody.isBlank()) {
            throw new IllegalArgumentException("messageBody must not be blank");
        }
    }
}
