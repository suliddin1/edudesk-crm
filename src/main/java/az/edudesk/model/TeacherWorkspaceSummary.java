package az.edudesk.model;

import java.util.List;
import java.util.Objects;

/**
 * Personal Teacher Portal summary showing assigned study groups, total students, and weekly timetable.
 */
public record TeacherWorkspaceSummary(
        Teacher teacher,
        List<GroupSummary> assignedGroups,
        List<ChildLessonSlot> weeklySchedule,
        int totalActiveStudents,
        int unreadMessages
) {
    public TeacherWorkspaceSummary {
        Objects.requireNonNull(teacher, "teacher must not be null");
        assignedGroups = assignedGroups == null ? List.of() : List.copyOf(assignedGroups);
        weeklySchedule = weeklySchedule == null ? List.of() : List.copyOf(weeklySchedule);
    }
}
