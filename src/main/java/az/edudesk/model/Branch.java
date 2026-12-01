package az.edudesk.model;

import java.util.Objects;

/**
 * Represents a branch or campus of an education centre, course, or kindergarten.
 */
public record Branch(
        long id,
        String name,
        CenterType centerType,
        String address,
        String phone,
        boolean active
) {
    public Branch {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Branch name must not be blank");
        }
        centerType = Objects.requireNonNullElse(centerType, CenterType.TRAINING_CENTER);
    }
}
