package az.edudesk.model;

/**
 * Weekly timetable lesson entry for a student's enrolled study group in the Parent Portal.
 */
public record ChildLessonSlot(
        int dayOfWeek,
        String startTime,
        String endTime,
        String groupName,
        String subjectName,
        String teacherName,
        String roomName
) {
    public ChildLessonSlot {
        if (dayOfWeek < 1 || dayOfWeek > 7) {
            throw new IllegalArgumentException("dayOfWeek must be between 1 and 7");
        }
        if (startTime == null || startTime.isBlank() || endTime == null || endTime.isBlank()) {
            throw new IllegalArgumentException("Lesson start/end times must not be blank");
        }
        if (groupName == null || groupName.isBlank()) {
            throw new IllegalArgumentException("groupName must not be blank");
        }
    }
}
