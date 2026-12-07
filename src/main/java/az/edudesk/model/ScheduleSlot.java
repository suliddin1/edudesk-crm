package az.edudesk.model;

import java.time.LocalTime;
import java.util.Objects;

/**
 * Recurring weekly timetable slot for a study group, teacher, and room.
 */
public record ScheduleSlot(
        long id,
        long branchId,
        long groupId,
        long teacherId,
        long roomId,
        int dayOfWeek,
        LocalTime startTime,
        LocalTime endTime,
        boolean active
) {
    public ScheduleSlot {
        if (dayOfWeek < 1 || dayOfWeek > 7) {
            throw new IllegalArgumentException("dayOfWeek must be between 1 (Monday) and 7 (Sunday)");
        }
        Objects.requireNonNull(startTime, "startTime must not be null");
        Objects.requireNonNull(endTime, "endTime must not be null");
        if (!endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("endTime must be after startTime");
        }
    }

    public boolean overlapsWith(ScheduleSlot other) {
        if (other == null || this.dayOfWeek != other.dayOfWeek) {
            return false;
        }
        return this.startTime.isBefore(other.endTime) && other.startTime.isBefore(this.endTime);
    }
}
