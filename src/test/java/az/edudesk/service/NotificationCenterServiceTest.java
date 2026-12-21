package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.NotificationEntry;
import az.edudesk.model.NotificationStats;
import az.edudesk.repository.AcademicRepository;
import az.edudesk.repository.NotificationRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificationCenterServiceTest {

    private AuthService authService;
    private NotificationCenterService service;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("notif_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        service = new NotificationCenterService(
                new NotificationRepository(db),
                new AcademicRepository(db),
                sessionManager
        );
    }

    @Test
    void broadcastsPersonalizedGroupMessagesAndDispatchesQueueThroughGateway() throws Exception {
        authService.login("admin@edudesk.az", "admin123");
        assertTrue(service.canSendNotifications());
        assertEquals(5, service.getTemplates().size());

        // Queue personalized SMS to all parents in group #1 (JAVA-2026-A: Murad & Ləman)
        NotificationCenterService.BroadcastResult queuedRes = service.broadcastToGroup(
                1L,
                NotificationChannel.SMS,
                "SCHEDULE_CHANGE",
                "Hörmətli {{parentName}}, {{studentName}} ({{groupName}}) sabah dərs 19:00-da olacaq.",
                false
        );
        assertEquals(2, queuedRes.queuedCount());
        assertEquals(0, queuedRes.sentCount());

        // Queue an invalid-phone single message to test FAILED gateway handling
        NotificationEntry badPhone = service.sendSingle(
                "123", "Test", NotificationChannel.WHATSAPP, "GENERAL_ANNOUNCEMENT", "Test body", false
        );
        assertEquals("QUEUED", badPhone.status());

        // Dispatch entire queue via simulated gateway
        NotificationCenterService.DispatchSummary dispatch = service.dispatchAllQueued();
        assertEquals(3, dispatch.processed());
        assertEquals(2, dispatch.sent());
        assertEquals(1, dispatch.failed());

        NotificationStats stats = service.getStats();
        assertEquals(4, stats.totalCount()); // 1 seeded + 3 new
        assertEquals(0, stats.queuedCount());
        assertEquals(3, stats.sentCount());
        assertEquals(1, stats.failedCount());
    }

    @Test
    void forbidsParentFromBroadcastingNotifications() throws Exception {
        authService.login("reshad.hasanov@mail.az", "parent123");
        assertFalse(service.canSendNotifications());
        assertThrows(SecurityException.class, () -> service.broadcastToGroup(
                1L, NotificationChannel.WHATSAPP, "GENERAL_ANNOUNCEMENT", "Unauthorized", true
        ));
    }
}
