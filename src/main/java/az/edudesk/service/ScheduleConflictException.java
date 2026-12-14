package az.edudesk.service;

import az.edudesk.model.ScheduleConflict;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Thrown when creating or rescheduling a lesson slot collides with an existing timetable entry.
 */
public final class ScheduleConflictException extends RuntimeException {

    private final List<ScheduleConflict> conflicts;

    public ScheduleConflictException(List<ScheduleConflict> conflicts) {
        super(formatMessage(conflicts));
        this.conflicts = List.copyOf(conflicts);
    }

    public List<ScheduleConflict> getConflicts() {
        return conflicts;
    }

    private static String formatMessage(List<ScheduleConflict> conflicts) {
        return conflicts.stream()
                .map(ScheduleConflict::message)
                .collect(Collectors.joining("; "));
    }
}
