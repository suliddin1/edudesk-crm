package az.edudesk.model;

/**
 * Aggregated per-student attendance breakdown across a date range and/or group filter.
 */
public record StudentAttendanceSummary(
        long studentId,
        String studentName,
        String qrToken,
        int presentCount,
        int lateCount,
        int absentCount,
        int excusedCount,
        int qrCheckInCount
) {
    public StudentAttendanceSummary {
        if (studentName == null || studentName.isBlank()) {
            throw new IllegalArgumentException("studentName must not be blank");
        }
        if (presentCount < 0 || lateCount < 0 || absentCount < 0 || excusedCount < 0 || qrCheckInCount < 0) {
            throw new IllegalArgumentException("Attendance counts cannot be negative");
        }
    }

    public int totalRecorded() {
        return presentCount + lateCount + absentCount + excusedCount;
    }

    public double attendanceRatePct() {
        int total = totalRecorded();
        if (total == 0) {
            return 0.0;
        }
        return Math.round(((presentCount + lateCount) * 1000.0) / total) / 10.0;
    }
}
