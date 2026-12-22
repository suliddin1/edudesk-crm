package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ChatContact;
import az.edudesk.model.MessageThreadItem;
import az.edudesk.model.TeacherWorkspaceSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagingAndTeacherRepositoryTest {

    private MessagingAndTeacherRepository repository;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("msg_teacher_repo_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();
        repository = new MessagingAndTeacherRepository(db);
    }

    @Test
    void exchangesMessagesMarksReadAndLoadsTeacherWorkspace() throws Exception {
        // Seeded: user #3 (Rəşad, PARENT) sent 1 unread message to user #2 (Aynur, TEACHER)
        assertEquals(1, repository.countTotalUnread(1L, 2L));

        List<ChatContact> contacts = repository.findContactsForUser(1L, 2L);
        assertEquals(2, contacts.size());
        assertEquals("Rəşad Həsənov", contacts.get(0).fullName());
        assertEquals(1, contacts.get(0).unreadCount());

        // Teacher replies to parent
        MessageThreadItem reply = repository.sendMessage(1L, 2L, 3L, "Çox sağ olun, Murad əla inkişaf edir!");
        assertEquals("Aynur Əliyeva", reply.senderName());
        assertEquals(2, repository.findConversation(1L, 2L, 3L, 50).size());

        // Mark parent's message to teacher as read
        assertEquals(1, repository.markConversationAsRead(1L, 3L, 2L));
        assertEquals(0, repository.countTotalUnread(1L, 2L));

        // Load teacher's personal workspace (user #2 = Aynur Əliyeva)
        TeacherWorkspaceSummary ws = repository.loadTeacherWorkspace(1L, 2L, false).orElseThrow();
        assertEquals("Aynur Əliyeva", ws.teacher().fullName());
        assertEquals(1, ws.assignedGroups().size());
        assertEquals(2, ws.totalActiveStudents());
        assertEquals(2, ws.weeklySchedule().size());
        assertTrue(ws.assignedGroups().get(0).group().name().equals("JAVA-2026-A"));
    }
}
