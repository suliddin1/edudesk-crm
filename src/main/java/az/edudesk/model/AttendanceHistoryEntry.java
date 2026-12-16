package az.edudesk.model;

import java.util.Objects;

/**
 * Joined attendance log row used in attendance history reports and CSV exports.
 */
public record AttendanceHistoryEntry(
        long id,
        long groupId,
        String groupName,
        long studentId,
        String studentName,
        String qrToken,
        String lessonDate,
        AttendanceStatus status,
        boolean viaQr,
        String notes,
        String recordedAt
) {
    public AttendanceHistoryEntry {
        if (groupName == null || groupName.isBlank()) {
            throw new IllegalArgumentException("groupName must not be blank");
        }
        if (studentName == null || studentName.isBlank()) {
            throw new IllegalArgumentException("studentName must not be blank");
        }
        if (lessonDate == null || lessonDate.isBlank()) {
            throw new IllegalArgumentException("lessonDate must not be blank");
        }
        Objects.requireNonNull(status, "status must not be null");
    }

    public String methodCode() {
        return viaQr ? "QR" : "MANUAL";
    }
}
