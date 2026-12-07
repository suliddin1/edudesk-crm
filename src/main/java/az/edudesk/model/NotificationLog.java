package az.edudesk.model;

import java.util.Objects;

/**
 * Outbound SMS, WhatsApp, or in-app notification record.
 */
public record NotificationLog(
        long id,
        long branchId,
        String recipientPhone,
        String recipientName,
        NotificationChannel channel,
        String templateCode,
        String messageBody,
        String status
) {
    public NotificationLog {
        if (recipientPhone == null || recipientPhone.isBlank()) {
            throw new IllegalArgumentException("recipientPhone must not be blank");
        }
        Objects.requireNonNull(channel, "channel must not be null");
        if (messageBody == null || messageBody.isBlank()) {
            throw new IllegalArgumentException("messageBody must not be blank");
        }
        status = (status == null || status.isBlank()) ? "QUEUED" : status.trim();
    }
}
