package az.edudesk.model;

import java.util.Objects;

/**
 * Attendance entry captured either via QR check-in or manual roll call.
 */
public record AttendanceRecord(
        long id,
        long branchId,
        long groupId,
        long studentId,
        String lessonDate,
        AttendanceStatus status,
        boolean viaQr,
        Long recordedBy,
        String notes
) {
    public AttendanceRecord {
        if (lessonDate == null || lessonDate.isBlank()) {
            throw new IllegalArgumentException("lessonDate must not be blank");
        }
        Objects.requireNonNull(status, "status must not be null");
    }
}
