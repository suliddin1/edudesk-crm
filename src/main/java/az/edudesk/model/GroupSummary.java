package az.edudesk.model;

import java.util.Objects;

/**
 * Enriched study group projection combining subject, teacher, classroom, and live occupancy count.
 */
public record GroupSummary(
        StudyGroup group,
        String subjectName,
        String teacherName,
        String roomName,
        int enrolledCount
) {
    public GroupSummary {
        Objects.requireNonNull(group, "group must not be null");
        if (enrolledCount < 0) {
            throw new IllegalArgumentException("enrolledCount must be non-negative");
        }
    }

    public int remainingSeats() {
        return Math.max(0, group.maxCapacity() - enrolledCount);
    }

    public boolean isFull() {
        return enrolledCount >= group.maxCapacity();
    }

    public String occupancyLabel() {
        return enrolledCount + " / " + group.maxCapacity();
    }
}
