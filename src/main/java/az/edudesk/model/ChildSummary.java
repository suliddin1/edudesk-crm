package az.edudesk.model;

import java.util.List;
import java.util.Objects;

/**
 * Child overview card displayed in the Parent Portal's child selector.
 */
public record ChildSummary(
        Student student,
        List<String> enrolledGroups,
        int attendedCount,
        int totalRecordedCount,
        double attendanceRatePct,
        int weeklyLessonCount
) {
    public ChildSummary {
        Objects.requireNonNull(student, "student must not be null");
        enrolledGroups = enrolledGroups == null ? List.of() : List.copyOf(enrolledGroups);
    }
}
