package az.edudesk.model;

import java.util.Objects;

/**
 * Represents a detected timetable conflict (room, teacher, or group double-booking).
 */
public record ScheduleConflict(
        ConflictType type,
        ScheduleEntry conflictingEntry,
        String message
) {
    public enum ConflictType {
        ROOM_DOUBLE_BOOKED,
        TEACHER_DOUBLE_BOOKED,
        GROUP_DOUBLE_BOOKED
    }

    public ScheduleConflict {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(conflictingEntry, "conflictingEntry must not be null");
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Conflict message must not be blank");
        }
    }
}
