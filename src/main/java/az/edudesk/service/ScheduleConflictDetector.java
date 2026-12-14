package az.edudesk.service;

import az.edudesk.model.ScheduleConflict;
import az.edudesk.model.ScheduleEntry;
import az.edudesk.model.ScheduleSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure domain service that detects room, teacher, and study-group timetable overlaps.
 */
public final class ScheduleConflictDetector {

    public List<ScheduleConflict> detect(ScheduleSlot candidate, List<ScheduleEntry> existingEntries) {
        Objects.requireNonNull(candidate, "candidate must not be null");
        if (existingEntries == null || existingEntries.isEmpty()) {
            return List.of();
        }

        List<ScheduleConflict> conflicts = new ArrayList<>();
        for (ScheduleEntry entry : existingEntries) {
            ScheduleSlot other = entry.slot();
            if (!other.active()) {
                continue;
            }
            // Ignore self when rescheduling an existing slot
            if (candidate.id() > 0 && candidate.id() == other.id()) {
                continue;
            }
            if (!candidate.overlapsWith(other)) {
                continue;
            }

            if (candidate.roomId() == other.roomId()) {
                conflicts.add(new ScheduleConflict(
                        ScheduleConflict.ConflictType.ROOM_DOUBLE_BOOKED,
                        entry,
                        "Otaq məşğuldur (" + entry.roomName() + " • " + entry.groupName() + " " + entry.timeRange() + ")"
                ));
            }
            if (candidate.teacherId() == other.teacherId()) {
                conflicts.add(new ScheduleConflict(
                        ScheduleConflict.ConflictType.TEACHER_DOUBLE_BOOKED,
                        entry,
                        "Müəllim məşğuldur (" + entry.teacherName() + " • " + entry.groupName() + " " + entry.timeRange() + ")"
                ));
            }
            if (candidate.groupId() == other.groupId()) {
                conflicts.add(new ScheduleConflict(
                        ScheduleConflict.ConflictType.GROUP_DOUBLE_BOOKED,
                        entry,
                        "Qrupun bu saatda başqa dərsi var (" + entry.groupName() + " " + entry.timeRange() + ")"
                ));
            }
        }
        return List.copyOf(conflicts);
    }
}
