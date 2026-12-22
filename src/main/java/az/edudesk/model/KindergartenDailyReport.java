package az.edudesk.model;

import java.time.LocalDate;

/**
 * Daily kindergarten care and activity summary (meals, nap duration, mood, activities, teacher notes)
 * recorded for a child and optionally shared with parents via WhatsApp.
 */
public record KindergartenDailyReport(
        long id,
        long branchId,
        long studentId,
        String studentName,
        String parentName,
        String parentPhone,
        LocalDate reportDate,
        MealStatus mealStatus,
        String mealNotes,
        int napMinutes,
        String napNotes,
        ChildMood mood,
        String activitiesSummary,
        String teacherNotes,
        Long recordedBy,
        String createdAt
) {
}
