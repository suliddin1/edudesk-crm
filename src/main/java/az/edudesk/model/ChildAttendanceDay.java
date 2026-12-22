package az.edudesk.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Single recorded lesson attendance entry on a child's monthly calendar.
 */
public record ChildAttendanceDay(
        LocalDate lessonDate,
        String groupName,
        AttendanceStatus status,
        boolean viaQr,
        String notes
) {
    public ChildAttendanceDay {
        Objects.requireNonNull(lessonDate, "lessonDate must not be null");
        if (groupName == null || groupName.isBlank()) {
            throw new IllegalArgumentException("groupName must not be blank");
        }
        Objects.requireNonNull(status, "status must not be null");
    }
}
