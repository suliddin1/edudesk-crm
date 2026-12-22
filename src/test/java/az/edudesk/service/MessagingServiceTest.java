package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.MessageThreadItem;
import az.edudesk.model.TeacherWorkspaceSummary;
import az.edudesk.repository.MessagingAndTeacherRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagingServiceTest {

    private AuthService authService;
    private MessagingService messagingService;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("messaging_svc_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        messagingService = new MessagingService(new MessagingAndTeacherRepository(db), sessionManager);
    }

    @Test
    void teacherViewsPersonalWorkspaceReadsParentMessageAndReplies() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertTrue(messagingService.canViewTeacherWorkspace());
        assertEquals(1, messagingService.getUnreadCount());

        TeacherWorkspaceSummary ws = messagingService.getMyTeacherWorkspace().orElseThrow();
        assertEquals("Aynur Əliyeva", ws.teacher().fullName());
        assertEquals(1, ws.assignedGroups().size());
        assertEquals(2, ws.weeklySchedule().size());

        // Opening thread with parent (#3) automatically marks message read
        List<MessageThreadItem> thread = messagingService.openConversation(3L);
        assertEquals(1, thread.size());
        assertEquals(0, messagingService.getUnreadCount());

        // Teacher replies to parent (#3)
        messagingService.sendDirectMessage(3L, "Salam Rəşad bəy, təşəkkür edirəm!");

        // Switch to parent login -> sees 1 unread reply from teacher (#2)
        authService.login("reshad.hasanov@mail.az", "parent123");
        assertFalse(messagingService.canViewTeacherWorkspace());
        assertEquals(1, messagingService.getUnreadCount());
        assertEquals(2, messagingService.openConversation(2L).size());
        assertEquals(0, messagingService.getUnreadCount());

        // Self-messaging is rejected
        assertThrows(IllegalArgumentException.class, () -> messagingService.sendDirectMessage(3L, "Self"));
    }
}
