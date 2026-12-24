package az.edudesk.service;

import az.edudesk.model.AuditLogEntry;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.AuditLogRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.PasswordHasher;
import az.edudesk.security.SessionManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/**
 * RBAC-protected service for Operational Audit Logging and User / Role Administration.
 */
public final class AuditAndAdminService {

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final SessionManager sessionManager;

    public AuditAndAdminService(
            AuditLogRepository auditLogRepository,
            UserRepository userRepository,
            SessionManager sessionManager
    ) {
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository, "auditLogRepository must not be null");
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public AuditLogEntry logAction(String action, String entityType, String entityId, String details) throws SQLException {
        User actor = sessionManager.requireCurrentUser();
        if (action == null || action.isBlank()) {
            throw new IllegalArgumentException("Audit action must not be blank");
        }
        if (entityType == null || entityType.isBlank()) {
            throw new IllegalArgumentException("Audit entityType must not be blank");
        }
        return auditLogRepository.record(
                sessionManager.getActiveBranchId(),
                actor.id(),
                actor.fullName(),
                actor.role().name(),
                action.trim(),
                entityType.trim(),
                entityId == null ? "" : entityId.trim(),
                details == null ? "" : details.trim()
        );
    }

    public List<AuditLogEntry> listAuditLogs(String actionFilter, String searchQuery, int limit) throws SQLException {
        User actor = sessionManager.requireCurrentUser();
        if (actor.role() != Role.ADMIN && actor.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER can view operational audit logs");
        }
        return auditLogRepository.findRecent(sessionManager.getActiveBranchId(), actionFilter, searchQuery, limit);
    }

    public List<User> listAllUsers() throws SQLException {
        requireAdmin();
        return userRepository.findAll();
    }

    public User createUser(
            long branchId,
            String fullName,
            String email,
            String phone,
            String rawPassword,
            Role role
    ) throws SQLException {
        requireAdmin();
        if (branchId <= 0) {
            throw new IllegalArgumentException("Valid branch ID is required");
        }
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("Full name is required");
        }
        if (email == null || email.isBlank() || !email.contains("@")) {
            throw new IllegalArgumentException("Valid email address is required");
        }
        if (rawPassword == null || rawPassword.length() < 6) {
            throw new IllegalArgumentException("Password must be at least 6 characters");
        }
        if (role == null) {
            throw new IllegalArgumentException("Role is required");
        }
        String normalizedEmail = email.trim().toLowerCase();
        if (userRepository.findByEmail(normalizedEmail).isPresent()) {
            throw new IllegalArgumentException("User already exists with email: " + normalizedEmail);
        }

        String hash = PasswordHasher.hash(rawPassword);
        User created = userRepository.save(new User(
                0L,
                branchId,
                fullName.trim(),
                normalizedEmail,
                phone == null ? "" : phone.trim(),
                hash,
                role,
                true
        ));
        logAction(
                "USER_CREATED",
                "USER",
                String.valueOf(created.id()),
                "Created " + created.email() + " (" + created.role().name() + ", branch #" + branchId + ")"
        );
        return created;
    }

    public User updateUserPermissions(long userId, long branchId, Role newRole, boolean active) throws SQLException {
        User admin = requireAdmin();
        if (userId <= 0 || branchId <= 0) {
            throw new IllegalArgumentException("Valid userId and branchId are required");
        }
        if (newRole == null) {
            throw new IllegalArgumentException("Role is required");
        }
        if (admin.id() == userId && (!active || newRole != Role.ADMIN)) {
            throw new IllegalStateException("Admin cannot deactivate or demote their own active account");
        }
        User target = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        boolean updated = userRepository.updateRoleAndStatus(userId, branchId, newRole, active);
        if (!updated) {
            throw new IllegalArgumentException("Failed to update user: " + userId);
        }
        logAction(
                "USER_PERMISSIONS_UPDATED",
                "USER",
                String.valueOf(userId),
                target.email() + ": role=" + newRole.name() + ", branch=#" + branchId + ", active=" + active
        );
        return userRepository.findById(userId).orElseThrow();
    }

    public Path exportAuditCsv(String actionFilter, String searchQuery, Path outputPath)
            throws SQLException, IOException {
        Objects.requireNonNull(outputPath, "outputPath must not be null");
        List<AuditLogEntry> logs = listAuditLogs(actionFilter, searchQuery, 500);
        StringBuilder sb = new StringBuilder();
        sb.append("ID,Timestamp,Actor,Role,Action,Entity,Entity ID,Details\n");
        for (AuditLogEntry entry : logs) {
            sb.append(entry.id()).append(',')
                    .append(csvCell(entry.createdAt())).append(',')
                    .append(csvCell(entry.actorName())).append(',')
                    .append(csvCell(entry.actorRole())).append(',')
                    .append(csvCell(entry.action())).append(',')
                    .append(csvCell(entry.entityType())).append(',')
                    .append(csvCell(entry.entityId())).append(',')
                    .append(csvCell(entry.details())).append('\n');
        }
        Files.writeString(outputPath, "\uFEFF" + sb, StandardCharsets.UTF_8);
        return outputPath;
    }

    private User requireAdmin() {
        User current = sessionManager.requireCurrentUser();
        if (current.role() != Role.ADMIN) {
            throw new SecurityException("ADMIN role is required for user and permission administration");
        }
        return current;
    }

    private String csvCell(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
