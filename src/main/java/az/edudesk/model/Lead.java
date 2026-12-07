package az.edudesk.model;

import java.util.Objects;

/**
 * Prospective student tracked in the CRM sales pipeline.
 */
public record Lead(
        long id,
        long branchId,
        String fullName,
        String phone,
        String source,
        String interestedSubject,
        LeadStage stage,
        Long assignedTo,
        String nextFollowUp,
        String notes
) {
    public Lead {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Lead fullName must not be blank");
        }
        if (phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("Lead phone must not be blank");
        }
        source = (source == null || source.isBlank()) ? "DIRECT" : source.trim();
        stage = Objects.requireNonNullElse(stage, LeadStage.NEW);
    }
}
