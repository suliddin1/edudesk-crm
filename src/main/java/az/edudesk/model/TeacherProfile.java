package az.edudesk.model;

import java.util.List;
import java.util.Objects;

/**
 * Aggregated detail profile for a teacher combining assigned study groups,
 * active student count, weekly scheduled lessons, and estimated monthly pay in AZN.
 */
public record TeacherProfile(
        Teacher teacher,
        List<String> assignedGroups,
        int activeStudentCount,
        int weeklyLessonsCount,
        double estimatedMonthlyPayAzn
) {
    public TeacherProfile {
        Objects.requireNonNull(teacher, "teacher must not be null");
        assignedGroups = assignedGroups == null ? List.of() : List.copyOf(assignedGroups);
    }
}
