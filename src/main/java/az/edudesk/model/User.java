package az.edudesk.model;

import java.util.Objects;

/**
 * Authenticated platform user scoped to a branch and role.
 */
public record User(
        long id,
        long branchId,
        String fullName,
        String email,
        String phone,
        String passwordHash,
        Role role,
        boolean active
) {
    public User {
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("User fullName must not be blank");
        }
        if (email == null || !email.contains("@")) {
            throw new IllegalArgumentException("User email must be valid");
        }
        Objects.requireNonNull(role, "role must not be null");
    }
}
