package az.edudesk.model;

import java.time.LocalTime;
import java.util.Objects;

/**
 * Outcome of a single QR badge check-in attempt for a student in a specific group and lesson date.
 */
public record QrCheckInResult(
        long studentId,
        String studentName,
        String qrToken,
        long groupId,
        String groupName,
        String lessonDate,
        AttendanceStatus status,
        boolean alreadyCheckedIn,
        LocalTime checkInTime
) {
    public QrCheckInResult {
        if (studentId <= 0) {
            throw new IllegalArgumentException("studentId must be positive");
        }
        if (studentName == null || studentName.isBlank()) {
            throw new IllegalArgumentException("studentName must not be blank");
        }
        if (qrToken == null || qrToken.isBlank()) {
            throw new IllegalArgumentException("qrToken must not be blank");
        }
        if (groupId <= 0) {
            throw new IllegalArgumentException("groupId must be positive");
        }
        if (groupName == null || groupName.isBlank()) {
            throw new IllegalArgumentException("groupName must not be blank");
        }
        if (lessonDate == null || lessonDate.isBlank()) {
            throw new IllegalArgumentException("lessonDate must not be blank");
        }
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(checkInTime, "checkInTime must not be null");
    }
}
