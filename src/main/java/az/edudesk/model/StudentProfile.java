package az.edudesk.model;

import java.util.List;
import java.util.Objects;

/**
 * Aggregated detail profile for a student, combining enrolled groups, total AZN payments,
 * attendance rate, and average exam performance.
 */
public record StudentProfile(
        Student student,
        List<String> enrolledGroups,
        double totalPaidAzn,
        int attendedLessons,
        int totalLessons,
        double attendanceRatePct,
        Double averageExamPct
) {
    public StudentProfile {
        Objects.requireNonNull(student, "student must not be null");
        enrolledGroups = enrolledGroups == null ? List.of() : List.copyOf(enrolledGroups);
    }
}
