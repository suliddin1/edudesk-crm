package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.NotificationEntry;
import az.edudesk.model.NotificationLog;
import az.edudesk.model.NotificationStats;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite repository for SMS & WhatsApp notification queueing, delivery status transitions,
 * filtered delivery log queries, and channel KPI stats.
 */
public final class NotificationRepository {

    private final DatabaseManager databaseManager;

    public NotificationRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<NotificationEntry> findByBranch(
            long branchId,
            NotificationChannel channelFilter,
            String statusFilter,
            String searchQuery,
            int limit
    ) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT id, branch_id, recipient_phone, recipient_name, channel,
                       template_code, message_body, status, created_at, sent_at
                FROM notifications
                WHERE branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (channelFilter != null) {
            sql.append(" AND channel = ?");
            params.add(channelFilter.name());
        }
        if (statusFilter != null && !statusFilter.isBlank()) {
            sql.append(" AND status = ?");
            params.add(statusFilter.trim().toUpperCase());
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            String like = "%" + searchQuery.trim().toLowerCase() + "%";
            sql.append("""
                     AND (
                        LOWER(recipient_phone) LIKE ?
                        OR LOWER(COALESCE(recipient_name, '')) LIKE ?
                        OR LOWER(template_code) LIKE ?
                        OR LOWER(message_body) LIKE ?
                    )
                    """);
            for (int i = 0; i < 4; i++) {
                params.add(like);
            }
        }
        sql.append(" ORDER BY id DESC LIMIT ?");
        params.add(Math.max(1, limit));

        List<NotificationEntry> entries = new ArrayList<>();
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

    public Optional<NotificationEntry> findById(long notificationId) throws SQLException {
        String sql = """
                SELECT id, branch_id, recipient_phone, recipient_name, channel,
                       template_code, message_body, status, created_at, sent_at
                FROM notifications
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, notificationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public NotificationEntry enqueue(NotificationLog log) throws SQLException {
        Objects.requireNonNull(log, "log must not be null");
        String sql = """
                INSERT INTO notifications (
                    branch_id, recipient_phone, recipient_name, channel, template_code, message_body, status
                ) VALUES (?, ?, ?, ?, ?, ?, 'QUEUED')
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, log.branchId());
            ps.setString(2, log.recipientPhone().trim());
            ps.setString(3, log.recipientName());
            ps.setString(4, log.channel().name());
            ps.setString(5, log.templateCode() != null && !log.templateCode().isBlank()
                    ? log.templateCode().trim() : "GENERAL_ANNOUNCEMENT");
            ps.setString(6, log.messageBody().trim());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return findById(id).orElseThrow();
                }
            }
            throw new SQLException("Failed to retrieve generated notification ID");
        }
    }

    public List<Long> enqueueBatch(List<NotificationLog> logs) throws SQLException {
        List<Long> ids = new ArrayList<>();
        if (logs == null || logs.isEmpty()) {
            return ids;
        }
        String sql = """
                INSERT INTO notifications (
                    branch_id, recipient_phone, recipient_name, channel, template_code, message_body, status
                ) VALUES (?, ?, ?, ?, ?, ?, 'QUEUED')
                """;
        try (Connection conn = databaseManager.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                for (NotificationLog log : logs) {
                    ps.setLong(1, log.branchId());
                    ps.setString(2, log.recipientPhone().trim());
                    ps.setString(3, log.recipientName());
                    ps.setString(4, log.channel().name());
                    ps.setString(5, log.templateCode() != null && !log.templateCode().isBlank()
                            ? log.templateCode().trim() : "GENERAL_ANNOUNCEMENT");
                    ps.setString(6, log.messageBody().trim());
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) {
                            ids.add(keys.getLong(1));
                        }
                    }
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(originalAutoCommit);
            }
        }
        return ids;
    }

    public boolean markStatus(long notificationId, String status) throws SQLException {
        String upper = Objects.requireNonNull(status, "status must not be null").trim().toUpperCase();
        String sql = "SENT".equals(upper)
                ? "UPDATE notifications SET status = 'SENT', sent_at = datetime('now') WHERE id = ?"
                : "UPDATE notifications SET status = ? WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if ("SENT".equals(upper)) {
                ps.setLong(1, notificationId);
            } else {
                ps.setString(1, upper);
                ps.setLong(2, notificationId);
            }
            return ps.executeUpdate() > 0;
        }
    }

    public NotificationStats computeStats(long branchId) throws SQLException {
        String sql = """
                SELECT COUNT(*) AS total_cnt,
                       SUM(CASE WHEN status = 'QUEUED' THEN 1 ELSE 0 END) AS queued_cnt,
                       SUM(CASE WHEN status = 'SENT' THEN 1 ELSE 0 END) AS sent_cnt,
                       SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failed_cnt,
                       SUM(CASE WHEN channel = 'WHATSAPP' THEN 1 ELSE 0 END) AS wa_cnt,
                       SUM(CASE WHEN channel = 'SMS' THEN 1 ELSE 0 END) AS sms_cnt
                FROM notifications
                WHERE branch_id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new NotificationStats(
                            rs.getInt("total_cnt"),
                            rs.getInt("queued_cnt"),
                            rs.getInt("sent_cnt"),
                            rs.getInt("failed_cnt"),
                            rs.getInt("wa_cnt"),
                            rs.getInt("sms_cnt")
                    );
                }
            }
        }
        return new NotificationStats(0, 0, 0, 0, 0, 0);
    }

    private NotificationEntry mapRow(ResultSet rs) throws SQLException {
        return new NotificationEntry(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getString("recipient_phone"),
                rs.getString("recipient_name"),
                NotificationChannel.valueOf(rs.getString("channel")),
                rs.getString("template_code"),
                rs.getString("message_body"),
                rs.getString("status"),
                rs.getString("created_at"),
                rs.getString("sent_at")
        );
    }
}
