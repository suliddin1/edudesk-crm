package az.edudesk.service;

import az.edudesk.config.BrandConfig;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.NotificationEntry;
import az.edudesk.model.NotificationLog;
import az.edudesk.model.NotificationStats;
import az.edudesk.model.NotificationTemplate;
import az.edudesk.model.Role;
import az.edudesk.model.Student;
import az.edudesk.model.StudyGroup;
import az.edudesk.model.User;
import az.edudesk.repository.AcademicRepository;
import az.edudesk.repository.NotificationRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Branch-scoped SMS & WhatsApp Notification Center managing message templates, single & bulk
 * study-group parent broadcasts, gateway queue dispatching, and delivery logs.
 */
public final class NotificationCenterService {

    public record DispatchSummary(int processed, int sent, int failed) {
    }

    public record BroadcastResult(int queuedCount, int sentCount, int failedCount) {
    }

    private final NotificationRepository notificationRepository;
    private final AcademicRepository academicRepository;
    private final SessionManager sessionManager;
    private final NotificationGateway gateway;

    public NotificationCenterService(
            NotificationRepository notificationRepository,
            AcademicRepository academicRepository,
            SessionManager sessionManager
    ) {
        this(notificationRepository, academicRepository, sessionManager, NotificationGateway.simulated());
    }

    public NotificationCenterService(
            NotificationRepository notificationRepository,
            AcademicRepository academicRepository,
            SessionManager sessionManager,
            NotificationGateway gateway
    ) {
        this.notificationRepository = Objects.requireNonNull(notificationRepository, "notificationRepository must not be null");
        this.academicRepository = Objects.requireNonNull(academicRepository, "academicRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
        this.gateway = Objects.requireNonNull(gateway, "gateway must not be null");
    }

    public boolean canSendNotifications() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER || u.role() == Role.TEACHER)
                .orElse(false);
    }

    public List<NotificationTemplate> getTemplates() {
        return NotificationTemplate.defaultTemplates();
    }

    public List<NotificationEntry> listNotifications(
            NotificationChannel channelFilter,
            String statusFilter,
            String searchQuery,
            int limit
    ) throws SQLException {
        sessionManager.requireCurrentUser();
        return notificationRepository.findByBranch(
                sessionManager.getActiveBranchId(), channelFilter, statusFilter, searchQuery, limit
        );
    }

    public NotificationStats getStats() throws SQLException {
        sessionManager.requireCurrentUser();
        return notificationRepository.computeStats(sessionManager.getActiveBranchId());
    }

    public NotificationEntry sendSingle(
            String recipientPhone,
            String recipientName,
            NotificationChannel channel,
            String templateCode,
            String messageBody,
            boolean dispatchNow
    ) throws SQLException {
        requireSendPermission();
        Objects.requireNonNull(channel, "channel must not be null");
        NotificationEntry queued = notificationRepository.enqueue(new NotificationLog(
                0L,
                sessionManager.getActiveBranchId(),
                recipientPhone,
                recipientName,
                channel,
                templateCode,
                messageBody,
                "QUEUED"
        ));
        if (dispatchNow) {
            dispatchEntry(queued);
            return notificationRepository.findById(queued.id()).orElse(queued);
        }
        return queued;
    }

    public BroadcastResult broadcastToGroup(
            long groupId,
            NotificationChannel channel,
            String templateCode,
            String bodyTemplate,
            boolean dispatchNow
    ) throws SQLException {
        requireSendPermission();
        Objects.requireNonNull(channel, "channel must not be null");
        if (bodyTemplate == null || bodyTemplate.isBlank()) {
            throw new IllegalArgumentException("Message template must not be blank");
        }

        StudyGroup group = academicRepository.findGroupById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Study group not found: #" + groupId));
        long branchId = sessionManager.getActiveBranchId();
        if (group.branchId() != branchId) {
            throw new IllegalStateException("Study group belongs to another branch");
        }

        List<Student> students = academicRepository.findEnrolledStudents(groupId);
        if (students.isEmpty()) {
            return new BroadcastResult(0, 0, 0);
        }

        NotificationTemplate tpl = new NotificationTemplate(
                templateCode != null && !templateCode.isBlank() ? templateCode : "GENERAL_ANNOUNCEMENT",
                "Custom",
                "Custom",
                channel,
                bodyTemplate
        );
        String today = LocalDate.now().toString();
        String brandName = BrandConfig.get().getAppName();

        List<NotificationLog> batch = new ArrayList<>();
        for (Student s : students) {
            if (s.parentPhone() == null || s.parentPhone().isBlank()) {
                continue;
            }
            String parentName = (s.parentName() != null && !s.parentName().isBlank()) ? s.parentName() : "valideyn";
            String rendered = tpl.render(Map.of(
                    "studentName", s.fullName(),
                    "parentName", parentName,
                    "groupName", group.name(),
                    "date", today,
                    "amount", BrandConfig.get().formatMoney(group.monthlyFeeAzn()),
                    "brandName", brandName
            ));
            batch.add(new NotificationLog(
                    0L, branchId, s.parentPhone(), parentName, channel, tpl.code(), rendered, "QUEUED"
            ));
        }

        List<Long> insertedIds = notificationRepository.enqueueBatch(batch);
        if (!dispatchNow) {
            return new BroadcastResult(insertedIds.size(), 0, 0);
        }

        int sent = 0;
        int failed = 0;
        for (Long id : insertedIds) {
            NotificationEntry entry = notificationRepository.findById(id).orElse(null);
            if (entry != null) {
                if (dispatchEntry(entry)) {
                    sent++;
                } else {
                    failed++;
                }
            }
        }
        return new BroadcastResult(insertedIds.size(), sent, failed);
    }

    public DispatchSummary dispatchAllQueued() throws SQLException {
        requireSendPermission();
        List<NotificationEntry> queued = notificationRepository.findByBranch(
                sessionManager.getActiveBranchId(), null, "QUEUED", null, 500
        );
        int sent = 0;
        int failed = 0;
        for (NotificationEntry entry : queued) {
            if (dispatchEntry(entry)) {
                sent++;
            } else {
                failed++;
            }
        }
        return new DispatchSummary(queued.size(), sent, failed);
    }

    public boolean retryOrDispatchSingle(long notificationId) throws SQLException {
        requireSendPermission();
        NotificationEntry entry = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new IllegalArgumentException("Notification not found: #" + notificationId));
        return dispatchEntry(entry);
    }

    private boolean dispatchEntry(NotificationEntry entry) throws SQLException {
        NotificationGateway.DispatchResult result = gateway.send(entry);
        notificationRepository.markStatus(entry.id(), result.delivered() ? "SENT" : "FAILED");
        return result.delivered();
    }

    private void requireSendPermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER && user.role() != Role.TEACHER) {
            throw new SecurityException("Only ADMIN, MANAGER, or TEACHER users can send notifications");
        }
    }
}
