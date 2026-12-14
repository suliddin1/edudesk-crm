package az.edudesk.service;

import az.edudesk.model.ScheduleConflict;
import az.edudesk.model.ScheduleEntry;
import az.edudesk.model.ScheduleSlot;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleConflictDetectorTest {

    private final ScheduleConflictDetector detector = new ScheduleConflictDetector();

    private final ScheduleEntry mondayJava = new ScheduleEntry(
            new ScheduleSlot(10L, 1L, 1L, 1L, 101L, 1, LocalTime.of(18, 30), LocalTime.of(20, 30), true),
            "JAVA-2026-A", "Java Backend", "Aynur Əliyeva", "Otaq 101"
    );

    @Test
    void detectsRoomTeacherAndGroupConflictsSeparatelyAndTogether() {
        // Same room, different teacher & group, overlapping time
        ScheduleSlot roomClash = new ScheduleSlot(0L, 1L, 2L, 2L, 101L, 1, LocalTime.of(19, 0), LocalTime.of(21, 0), true);
        List<ScheduleConflict> roomConflicts = detector.detect(roomClash, List.of(mondayJava));
        assertEquals(1, roomConflicts.size());
        assertEquals(ScheduleConflict.ConflictType.ROOM_DOUBLE_BOOKED, roomConflicts.get(0).type());

        // Same teacher, different room & group, overlapping time
        ScheduleSlot teacherClash = new ScheduleSlot(0L, 1L, 2L, 1L, 202L, 1, LocalTime.of(18, 0), LocalTime.of(19, 0), true);
        List<ScheduleConflict> teacherConflicts = detector.detect(teacherClash, List.of(mondayJava));
        assertEquals(1, teacherConflicts.size());
        assertEquals(ScheduleConflict.ConflictType.TEACHER_DOUBLE_BOOKED, teacherConflicts.get(0).type());

        // Same group, same teacher, same room -> all 3 conflict types reported
        ScheduleSlot tripleClash = new ScheduleSlot(0L, 1L, 1L, 1L, 101L, 1, LocalTime.of(19, 0), LocalTime.of(20, 0), true);
        assertEquals(3, detector.detect(tripleClash, List.of(mondayJava)).size());
    }

    @Test
    void allowsBackToBackDifferentDaysAndSelfReschedule() {
        ScheduleSlot backToBack = new ScheduleSlot(0L, 1L, 1L, 1L, 101L, 1, LocalTime.of(20, 30), LocalTime.of(22, 0), true);
        assertTrue(detector.detect(backToBack, List.of(mondayJava)).isEmpty());

        ScheduleSlot tuesdaySameTime = new ScheduleSlot(0L, 1L, 1L, 1L, 101L, 2, LocalTime.of(18, 30), LocalTime.of(20, 30), true);
        assertTrue(detector.detect(tuesdaySameTime, List.of(mondayJava)).isEmpty());

        // Rescheduling slot #10 slightly earlier must not conflict with itself
        ScheduleSlot selfShift = new ScheduleSlot(10L, 1L, 1L, 1L, 101L, 1, LocalTime.of(18, 0), LocalTime.of(20, 0), true);
        assertTrue(detector.detect(selfShift, List.of(mondayJava)).isEmpty());
    }
}
