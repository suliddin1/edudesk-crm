package az.edudesk.model;

import java.util.Collection;

/**
 * Aggregated attendance counts and rate percentage for a study group or period.
 */
public record GroupAttendanceStats(
        int presentCount,
        int lateCount,
        int absentCount,
        int excusedCount,
        double attendanceRatePct
) {
    public int totalRecorded() {
        return presentCount + lateCount + absentCount + excusedCount;
    }

    public static GroupAttendanceStats fromStatuses(Collection<AttendanceStatus> statuses) {
        int present = 0;
        int late = 0;
        int absent = 0;
        int excused = 0;
        if (statuses != null) {
            for (AttendanceStatus status : statuses) {
                if (status == null) {
                    continue;
                }
                switch (status) {
                    case PRESENT -> present++;
                    case LATE -> late++;
                    case ABSENT -> absent++;
                    case EXCUSED -> excused++;
                }
            }
        }
        int total = present + late + absent + excused;
        double rate = total == 0 ? 0.0 : Math.round(((present + late) * 1000.0) / total) / 10.0;
        return new GroupAttendanceStats(present, late, absent, excused, rate);
    }
}
