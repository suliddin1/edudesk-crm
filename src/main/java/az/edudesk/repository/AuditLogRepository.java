package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.AuditLogEntry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * SQLite repository for recording and querying operational audit trail entries.
 */
public final class AuditLogRepository {

    private final DatabaseManager databaseManager;

    public AuditLogRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public AuditLogEntry record(
            long branchId,
            Long actorUserId,
            String actorName,
            String actorRole,
            String action,
            String entityType,
            String entityId,
            String details
    ) throws SQLException {
        String sql = """
                INSERT INTO audit_logs (
                    branch_id, actor_user_id, actor_name, actor_role,
                    action, entity_type, entity_id, details
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, branchId);
            if (actorUserId == null) {
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setLong(2, actorUserId);
            }
            ps.setString(3, safe(actorName));
            ps.setString(4, safe(actorRole));
            ps.setString(5, safe(action));
            ps.setString(6, safe(entityType));
            ps.setString(7, safe(entityId));
            ps.setString(8, safe(details));
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return findById(conn, id);
                }
            }
            throw new SQLException("Failed to retrieve generated audit log ID");
        }
    }

    public List<AuditLogEntry> findRecent(long branchId, String actionFilter, String searchQuery, int limit)
            throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT id, branch_id, actor_user_id, actor_name, actor_role,
                       action, entity_type, entity_id, details, created_at
                FROM audit_logs
                WHERE branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (actionFilter != null && !actionFilter.isBlank() && !"ALL".equalsIgnoreCase(actionFilter.trim())) {
            sql.append(" AND action = ?");
            params.add(actionFilter.trim());
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            String like = "%" + searchQuery.trim().toLowerCase() + "%";
            sql.append("""
                     AND (LOWER(actor_name) LIKE ?
                          OR LOWER(action) LIKE ?
                          OR LOWER(entity_type) LIKE ?
                          OR LOWER(COALESCE(entity_id, '')) LIKE ?
                          OR LOWER(COALESCE(details, '')) LIKE ?)
                    """);
            for (int i = 0; i < 5; i++) {
                params.add(like);
            }
        }
        sql.append(" ORDER BY id DESC LIMIT ?");
        params.add(Math.max(1, limit));

        List<AuditLogEntry> entries = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(mapRow(rs));
                }
            }
        }
        return entries;
    }

    public long countByBranch(long branchId) throws SQLException {
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM audit_logs WHERE branch_id = ?")) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    private AuditLogEntry findById(Connection conn, long id) throws SQLException {
        String sql = """
                SELECT id, branch_id, actor_user_id, actor_name, actor_role,
                       action, entity_type, entity_id, details, created_at
                FROM audit_logs WHERE id = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        }
        throw new SQLException("Audit log entry not found: " + id);
    }

    private AuditLogEntry mapRow(ResultSet rs) throws SQLException {
        long actorIdVal = rs.getLong("actor_user_id");
        Long actorUserId = rs.wasNull() ? null : actorIdVal;
        return new AuditLogEntry(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                actorUserId,
                rs.getString("actor_name"),
                rs.getString("actor_role"),
                rs.getString("action"),
                rs.getString("entity_type"),
                rs.getString("entity_id") == null ? "" : rs.getString("entity_id"),
                rs.getString("details") == null ? "" : rs.getString("details"),
                rs.getString("created_at")
        );
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
