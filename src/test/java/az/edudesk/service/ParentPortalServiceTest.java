package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ChildLessonSlot;
import az.edudesk.model.ChildSummary;
import az.edudesk.repository.ParentPortalRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParentPortalServiceTest {

    private AuthService authService;
    private ParentPortalService portalService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("parent_portal_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        portalService = new ParentPortalService(new ParentPortalRepository(db), sessionManager);
    }

    @Test
    void parentViewsOwnChildAttendanceCalendarAndWeeklyScheduleButCannotAccessOtherChildren() throws Exception {
        authService.login("reshad.hasanov@mail.az", "parent123");
        assertTrue(portalService.isPortalPrimaryRole());

        List<ChildSummary> children = portalService.listAccessibleChildren();
        assertEquals(1, children.size());
        long muradId = children.get(0).student().id();
        assertEquals(1L, muradId);

        ParentPortalService.MonthlyAttendanceCalendar dec = portalService.getMonthlyAttendanceCalendar(
                muradId, YearMonth.of(2026, 12)
        );
        assertEquals(1, dec.presentCount());
        assertEquals(100.0, dec.attendanceRatePct());
        assertTrue(dec.entriesByDate().containsKey(LocalDate.of(2026, 12, 1)));

        Map<DayOfWeek, List<ChildLessonSlot>> weekly = portalService.getChildWeeklySchedule(muradId);
        assertEquals(1, weekly.get(DayOfWeek.MONDAY).size());
        assertEquals(1, weekly.get(DayOfWeek.WEDNESDAY).size());
        assertTrue(weekly.get(DayOfWeek.TUESDAY).isEmpty());

        // Strict IDOR protection: Parent cannot inspect student #2 (Ləman) or #3 (Tural)
        assertThrows(SecurityException.class,
                () -> portalService.getMonthlyAttendanceCalendar(2L, YearMonth.of(2026, 12)));
        assertThrows(SecurityException.class,
                () -> portalService.getChildWeeklySchedule(3L));
        assertThrows(SecurityException.class,
                () -> portalService.getChildExamResults(2L));
        assertThrows(SecurityException.class,
                () -> portalService.getChildFinanceSnapshot(2L, YearMonth.of(2026, 12)));

        // Parent can inspect own child's exam results, payments/debt, and personal notifications
        assertEquals(1, portalService.getChildExamResults(muradId).size());
        assertEquals(252.0, portalService.getChildFinanceSnapshot(muradId, YearMonth.of(2026, 12)).monthlyPaidAzn());
        assertEquals(1, portalService.getChildParentNotifications(muradId, 20).size());
    }

    @Test
    void adminCanPreviewAllBranchChildrenWhileTeacherIsBlocked() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertFalse(portalService.isPortalPrimaryRole());
        assertEquals(3, portalService.listAccessibleChildren().size());

        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertThrows(SecurityException.class, () -> portalService.listAccessibleChildren());
    }
}
