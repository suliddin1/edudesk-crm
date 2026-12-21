package az.edudesk.service;

import az.edudesk.model.NotificationEntry;

/**
 * Pluggable SMS / WhatsApp Business API delivery adapter.
 * Implementations can bridge to real providers (e.g., WhatsApp Cloud API, local Azerbaijani SMS gateways)
 * while {@link SimulatedGateway} offers full offline desktop simulation and phone validation.
 */
@FunctionalInterface
public interface NotificationGateway {

    record DispatchResult(boolean delivered, String providerReference, String errorMessage) {
    }

    DispatchResult send(NotificationEntry entry);

    /**
     * Local offline simulator that validates phone format (at least 7 digits) and simulates instant delivery.
     */
    static NotificationGateway simulated() {
        return entry -> {
            String phone = entry.recipientPhone() != null ? entry.recipientPhone().trim() : "";
            String digits = phone.replaceAll("\\D", "");
            if (digits.length() < 7) {
                return new DispatchResult(false, null, "Invalid recipient phone number: " + phone);
            }
            String ref = entry.channel().name() + "-SIM-" + entry.id();
            return new DispatchResult(true, ref, null);
        };
    }
}
