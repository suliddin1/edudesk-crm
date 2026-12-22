package az.edudesk.model;

import java.util.Objects;

/**
 * Contact entry in the direct messaging sidebar with unread message counter.
 */
public record ChatContact(
        long userId,
        String fullName,
        Role role,
        String email,
        int unreadCount
) {
    public ChatContact {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("fullName must not be blank");
        }
        Objects.requireNonNull(role, "role must not be null");
        if (unreadCount < 0) {
            throw new IllegalArgumentException("unreadCount cannot be negative");
        }
    }
}
