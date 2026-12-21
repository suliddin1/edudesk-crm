package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadActivity;
import az.edudesk.model.LeadActivityType;
import az.edudesk.model.LeadSourceStat;
import az.edudesk.model.LeadStage;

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
 * SQLite repository for CRM lead activity logs (calls/meetings/WhatsApp/notes),
 * due callback reminders, and acquisition-source conversion analytics.
 */
public final class LeadActivityRepository {

    private final DatabaseManager databaseManager;

    public LeadActivityRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public LeadActivity recordActivity(long leadId, LeadActivityType type, String summary, Long createdBy)
            throws SQLException {
        Objects.requireNonNull(type, "type must not be null");
        if (summary == null || summary.isBlank()) {
            throw new IllegalArgumentException("summary must not be blank");
        }
        String sql = """
                INSERT INTO lead_activities (lead_id, activity_type, summary, created_by)
                VALUES (?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, leadId);
            ps.setString(2, type.name());
            ps.setString(3, summary.trim());
            if (createdBy != null) {
                ps.setLong(4, createdBy);
            } else {
                ps.setNull(4, Types.INTEGER);
            }
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return findByLead(leadId).stream()
                            .filter(a -> a.id() == id)
                            .findFirst()
                            .orElse(new LeadActivity(id, leadId, type, summary.trim(), createdBy, null, null));
                }
            }
            throw new SQLException("Failed to retrieve generated lead activity ID");
        }
    }

    public List<LeadActivity> findByLead(long leadId) throws SQLException {
        String sql = """
                SELECT la.id, la.lead_id, la.activity_type, la.summary, la.created_by,
                       u.full_name AS created_by_name, la.created_at
                FROM lead_activities la
                LEFT JOIN users u ON u.id = la.created_by
                WHERE la.lead_id = ?
                ORDER BY la.id DESC
                """;
        List<LeadActivity> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, leadId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long rawBy = rs.getLong("created_by");
                    Long by = rs.wasNull() ? null : rawBy;
                    list.add(new LeadActivity(
                            rs.getLong("id"),
                            rs.getLong("lead_id"),
                            LeadActivityType.valueOf(rs.getString("activity_type")),
                            rs.getString("summary"),
                            by,
                            rs.getString("created_by_name"),
                            rs.getString("created_at")
                    ));
                }
            }
        }
        return list;
    }

    public List<Lead> findDueFollowUps(long branchId, String upToDateIso) throws SQLException {
        String sql = """
                SELECT id, branch_id, full_name, phone, source, interested_subject,
                       stage, assigned_to, next_follow_up, notes
                FROM leads
                WHERE branch_id = ?
                  AND stage NOT IN ('ENROLLED', 'LOST')
                  AND next_follow_up IS NOT NULL
                  AND next_follow_up <> ''
                  AND next_follow_up <= ?
                ORDER BY next_follow_up ASC, id ASC
                """;
        List<Lead> due = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setString(2, upToDateIso);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long rawAssigned = rs.getLong("assigned_to");
                    Long assignedTo = rs.wasNull() ? null : rawAssigned;
                    due.add(new Lead(
                            rs.getLong("id"),
                            rs.getLong("branch_id"),
                            rs.getString("full_name"),
                            rs.getString("phone"),
                            rs.getString("source"),
                            rs.getString("interested_subject"),
                            LeadStage.valueOf(rs.getString("stage")),
                            assignedTo,
                            rs.getString("next_follow_up"),
                            rs.getString("notes")
                    ));
                }
            }
        }
        return due;
    }

    public List<LeadSourceStat> summarizeBySource(long branchId) throws SQLException {
        String sql = """
                SELECT source,
                       COUNT(*) AS total_cnt,
                       SUM(CASE WHEN stage = 'ENROLLED' THEN 1 ELSE 0 END) AS enrolled_cnt,
                       SUM(CASE WHEN stage = 'LOST' THEN 1 ELSE 0 END) AS lost_cnt
                FROM leads
                WHERE branch_id = ?
                GROUP BY source
                ORDER BY total_cnt DESC, source ASC
                """;
        List<LeadSourceStat> stats = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    stats.add(new LeadSourceStat(
                            rs.getString("source"),
                            rs.getInt("total_cnt"),
                            rs.getInt("enrolled_cnt"),
                            rs.getInt("lost_cnt")
                    ));
                }
            }
        }
        return stats;
    }
}
