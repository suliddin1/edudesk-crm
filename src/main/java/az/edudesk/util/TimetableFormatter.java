package az.edudesk.util;

import az.edudesk.config.I18n;
import az.edudesk.model.ScheduleEntry;

import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Formatting, strict time parsing, and weekly grouping helpers for the timetable UI.
 */
public final class TimetableFormatter {

    private static final DateTimeFormatter STRICT_HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private TimetableFormatter() {
    }

    public static String dayName(int dayOfWeek) {
        if (dayOfWeek < 1 || dayOfWeek > 7) {
            throw new IllegalArgumentException("dayOfWeek must be between 1 and 7");
        }
        return I18n.t("schedule.day." + dayOfWeek);
    }

    public static LocalTime parseTimeStrict(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Time value must not be blank (expected HH:mm)");
        }
        try {
            return LocalTime.parse(raw.trim(), STRICT_HH_MM);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid time format '" + raw.trim() + "' — expected HH:mm (e.g. 18:30)", e);
        }
    }

    public static Map<Integer, List<ScheduleEntry>> groupByDayOfWeek(List<ScheduleEntry> entries) {
        Map<Integer, List<ScheduleEntry>> grouped = new LinkedHashMap<>();
        for (int day = 1; day <= 7; day++) {
            grouped.put(day, new ArrayList<>());
        }
        if (entries != null) {
            for (ScheduleEntry entry : entries) {
                grouped.get(entry.slot().dayOfWeek()).add(entry);
            }
            for (List<ScheduleEntry> dayList : grouped.values()) {
                dayList.sort(Comparator.comparing(e -> e.slot().startTime()));
            }
        }
        return grouped;
    }

    public static double totalWeeklyHours(List<ScheduleEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return 0.0;
        }
        long totalMinutes = 0;
        for (ScheduleEntry entry : entries) {
            totalMinutes += Duration.between(entry.slot().startTime(), entry.slot().endTime()).toMinutes();
        }
        return Math.round((totalMinutes / 60.0) * 10.0) / 10.0;
    }
}
