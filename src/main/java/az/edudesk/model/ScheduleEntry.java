package az.edudesk.model;

import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Enriched weekly timetable entry joining a {@link ScheduleSlot} with display names
 * for its study group, subject, teacher, and classroom.
 */
public record ScheduleEntry(
        ScheduleSlot slot,
        String groupName,
        String subjectName,
        String teacherName,
        String roomName
) {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    public ScheduleEntry {
        Objects.requireNonNull(slot, "slot must not be null");
    }

    public String timeRange() {
        return slot.startTime().format(TIME_FMT) + " - " + slot.endTime().format(TIME_FMT);
    }
}
