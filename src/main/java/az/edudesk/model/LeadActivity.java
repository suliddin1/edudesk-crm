package az.edudesk.model;

import java.util.Objects;

/**
 * Recorded call, meeting, WhatsApp touchpoint, or note on a CRM lead timeline.
 */
public record LeadActivity(
        long id,
        long leadId,
        LeadActivityType type,
        String summary,
        Long createdBy,
        String createdByName,
        String createdAt
) {
    public LeadActivity {
        Objects.requireNonNull(type, "type must not be null");
        if (summary == null || summary.isBlank()) {
            throw new IllegalArgumentException("Activity summary must not be blank");
        }
    }
}
