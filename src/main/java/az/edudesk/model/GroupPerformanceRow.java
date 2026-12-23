package az.edudesk.model;

/**
 * Per-group operational, academic, and financial performance snapshot for executive reporting.
 */
public record GroupPerformanceRow(
        long groupId,
        String groupName,
        String subjectName,
        int enrolledStudents,
        int maxCapacity,
        double occupancyPct,
        double attendanceRatePct,
        double averageExamPct,
        double monthlyRevenueAzn
) {
}
