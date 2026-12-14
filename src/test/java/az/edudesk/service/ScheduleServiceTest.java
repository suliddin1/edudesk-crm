package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ScheduleConflict;
import az.edudesk.model.ScheduleSlot;
import az.edudesk.repository.ScheduleRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleServiceTest {

    private AuthService authService;
    private ScheduleService scheduleService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("schedule_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        scheduleService = new ScheduleService(new ScheduleRepository(db), sessionManager);
    }

    @Test
    void blocksRoomAndTeacherConflictsAndAllowsValidCreateRescheduleCancel() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(scheduleService.canManageSchedule());

        // Monday 18:30-20:30 has JAVA-2026-A (group=1, teacher=1, room=1)
        // Trying to book IELTS (group=2, teacher=2) in room=1 on Monday 19:00-20:00 must fail
        ScheduleConflictException roomEx = assertThrows(ScheduleConflictException.class, () ->
                scheduleService.createSlot(2L, 2L, 1L, 1, LocalTime.of(19, 0), LocalTime.of(20, 0))
        );
        assertEquals(ScheduleConflict.ConflictType.ROOM_DOUBLE_BOOKED, roomEx.getConflicts().get(0).type());

        // Booking IELTS on Thursday 17:00-18:30 in room=2 succeeds
        ScheduleSlot created = scheduleService.createSlot(2L, 2L, 2L, 4, LocalTime.of(17, 0), LocalTime.of(18, 30));
        assertTrue(created.id() > 0);
        assertEquals(4, scheduleService.listWeeklySchedule(null, null, null, null).size());

        // Rescheduling same slot to 17:30-19:00 must not self-conflict
        ScheduleSlot shifted = scheduleService.rescheduleSlot(
                created.id(), 2L, 2L, 4, LocalTime.of(17, 30), LocalTime.of(19, 0)
        );
        assertEquals(LocalTime.of(17, 30), shifted.startTime());

        assertTrue(scheduleService.cancelSlot(created.id()));
        assertEquals(3, scheduleService.listWeeklySchedule(null, null, null, null).size());
    }

    @Test
    void teacherCanViewScheduleButCannotModifySlots() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertFalse(scheduleService.canManageSchedule());
        assertEquals(1, scheduleService.listByDayOfWeek(1).size());

        assertThrows(SecurityException.class, () ->
                scheduleService.createSlot(1L, 1L, 1L, 5, LocalTime.of(10, 0), LocalTime.of(12, 0))
        );
        assertThrows(SecurityException.class, () -> scheduleService.cancelSlot(1L));
    }
}
