package az.edudesk.model;

/**
 * Represents one student row inside a study group's daily roll-call sheet.
 * {@code status} is null when attendance has not yet been recorded for the chosen date.
 */
public record AttendanceSheetRow(
        long studentId,
        String studentName,
        String qrToken,
        String parentPhone,
        AttendanceStatus status,
        boolean viaQr,
        String notes
) {
    public boolean isRecorded() {
        return status != null;
    }
}
