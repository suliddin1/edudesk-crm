package az.edudesk.service;

import az.edudesk.model.ChatContact;
import az.edudesk.model.MessageThreadItem;
import az.edudesk.model.Role;
import az.edudesk.model.TeacherWorkspaceSummary;
import az.edudesk.model.User;
import az.edudesk.repository.MessagingAndTeacherRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Branch-scoped service for Parent-Teacher-Admin direct messaging and the personal Teacher Portal.
 */
public final class MessagingService {

    private final MessagingAndTeacherRepository repository;
    private final SessionManager sessionManager;

    public MessagingService(MessagingAndTeacherRepository repository, SessionManager sessionManager) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public User getCurrentUser() {
        return sessionManager.requireCurrentUser();
    }

    public List<ChatContact> listContacts() throws SQLException {
        User current = sessionManager.requireCurrentUser();
        return repository.findContactsForUser(sessionManager.getActiveBranchId(), current.id());
    }

    public List<MessageThreadItem> openConversation(long peerUserId) throws SQLException {
        User current = sessionManager.requireCurrentUser();
        if (peerUserId == current.id()) {
            throw new IllegalArgumentException("Cannot open a direct message thread with yourself");
        }
        long branchId = sessionManager.getActiveBranchId();
        repository.markConversationAsRead(branchId, peerUserId, current.id());
        return repository.findConversation(branchId, current.id(), peerUserId, 200);
    }

    public MessageThreadItem sendDirectMessage(long receiverUserId, String body) throws SQLException {
        User current = sessionManager.requireCurrentUser();
        if (receiverUserId == current.id()) {
            throw new IllegalArgumentException("Cannot send a message to yourself");
        }
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Message text must not be empty");
        }
        return repository.sendMessage(sessionManager.getActiveBranchId(), current.id(), receiverUserId, body);
    }

    public int getUnreadCount() throws SQLException {
        User current = sessionManager.requireCurrentUser();
        return repository.countTotalUnread(sessionManager.getActiveBranchId(), current.id());
    }

    public boolean canViewTeacherWorkspace() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.TEACHER || u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public Optional<TeacherWorkspaceSummary> getMyTeacherWorkspace() throws SQLException {
        User current = sessionManager.requireCurrentUser();
        if (current.role() != Role.TEACHER && current.role() != Role.ADMIN && current.role() != Role.MANAGER) {
            return Optional.empty();
        }
        boolean allowFallback = current.role() == Role.ADMIN || current.role() == Role.MANAGER;
        return repository.loadTeacherWorkspace(sessionManager.getActiveBranchId(), current.id(), allowFallback);
    }
}
