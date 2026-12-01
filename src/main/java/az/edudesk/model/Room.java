package az.edudesk.model;

/**
 * Physical classroom or kindergarten room within a branch.
 */
public record Room(
        long id,
        long branchId,
        String name,
        int capacity,
        String floor,
        boolean active
) {
    public Room {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Room name must not be blank");
        }
        if (capacity <= 0) {
            throw new IllegalArgumentException("Room capacity must be positive");
        }
    }
}
