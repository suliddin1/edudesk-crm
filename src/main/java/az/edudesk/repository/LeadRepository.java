package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.Lead;
import az.edudesk.model.LeadStage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite repository for CRM prospective students ({@link Lead}) and Kanban pipeline stage transitions.
 */
public final class LeadRepository {

    private final DatabaseManager databaseManager;

    public LeadRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<Lead> findByBranch(
            long branchId,
            LeadStage stageFilter,
            String sourceFilter,
            String searchQuery
    ) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT id, branch_id, full_name, phone, source, interested_subject,
                       stage, assigned_to, next_follow_up, notes
                FROM leads
                WHERE branch_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (stageFilter != null) {
            sql.append(" AND stage = ?");
            params.add(stageFilter.name());
        }
        if (sourceFilter != null && !sourceFilter.isBlank()) {
            sql.append(" AND UPPER(source) = UPPER(?)");
            params.add(sourceFilter.trim());
        }
        if (searchQuery != null && !searchQuery.isBlank()) {
            String like = "%" + searchQuery.trim().toLowerCase() + "%";
            sql.append("""
                     AND (
                        LOWER(full_name) LIKE ?
                        OR LOWER(phone) LIKE ?
                        OR LOWER(COALESCE(interested_subject, '')) LIKE ?
                        OR LOWER(COALESCE(notes, '')) LIKE ?
                    )
                    """);
            for (int i = 0; i < 4; i++) {
                params.add(like);
            }
        }
        sql.append(" ORDER BY id DESC");

        List<Lead> leads = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    leads.add(mapRow(rs));
                }
            }
        }
        return leads;
    }

    public Optional<Lead> findById(long leadId) throws SQLException {
        String sql = """
                SELECT id, branch_id, full_name, phone, source, interested_subject,
                       stage, assigned_to, next_follow_up, notes
                FROM leads
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, leadId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Lead create(Lead lead) throws SQLException {
        Objects.requireNonNull(lead, "lead must not be null");
        String sql = """
                INSERT INTO leads (
                    branch_id, full_name, phone, source, interested_subject,
                    stage, assigned_to, next_follow_up, notes
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, lead.branchId());
            ps.setString(2, lead.fullName().trim());
            ps.setString(3, lead.phone().trim());
            ps.setString(4, lead.source().trim().toUpperCase());
            ps.setString(5, lead.interestedSubject());
            ps.setString(6, lead.stage().name());
            if (lead.assignedTo() != null) {
                ps.setLong(7, lead.assignedTo());
            } else {
                ps.setNull(7, Types.INTEGER);
            }
            ps.setString(8, lead.nextFollowUp());
            ps.setString(9, lead.notes());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new Lead(
                            keys.getLong(1), lead.branchId(), lead.fullName().trim(), lead.phone().trim(),
                            lead.source().trim().toUpperCase(), lead.interestedSubject(), lead.stage(),
                            lead.assignedTo(), lead.nextFollowUp(), lead.notes()
                    );
                }
            }
            throw new SQLException("Failed to retrieve generated lead ID");
        }
    }

    public boolean updateStage(long leadId, long branchId, LeadStage newStage) throws SQLException {
        Objects.requireNonNull(newStage, "newStage must not be null");
        String sql = "UPDATE leads SET stage = ? WHERE id = ? AND branch_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newStage.name());
            ps.setLong(2, leadId);
            ps.setLong(3, branchId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateFollowUpAndNotes(long leadId, long branchId, String nextFollowUp, String notes)
            throws SQLException {
        String sql = "UPDATE leads SET next_follow_up = ?, notes = ? WHERE id = ? AND branch_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, nextFollowUp);
            ps.setString(2, notes);
            ps.setLong(3, leadId);
            ps.setLong(4, branchId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean delete(long leadId, long branchId) throws SQLException {
        String sql = "DELETE FROM leads WHERE id = ? AND branch_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, leadId);
            ps.setLong(2, branchId);
            return ps.executeUpdate() > 0;
        }
    }

    public Map<LeadStage, Integer> countByStage(long branchId) throws SQLException {
        Map<LeadStage, Integer> counts = new EnumMap<>(LeadStage.class);
        for (LeadStage stage : LeadStage.values()) {
            counts.put(stage, 0);
        }
        String sql = "SELECT stage, COUNT(*) AS cnt FROM leads WHERE branch_id = ? GROUP BY stage";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    counts.put(LeadStage.valueOf(rs.getString("stage")), rs.getInt("cnt"));
                }
            }
        }
        return counts;
    }

    public List<String> listDistinctSources(long branchId) throws SQLException {
        String sql = "SELECT DISTINCT source FROM leads WHERE branch_id = ? ORDER BY source ASC";
        List<String> sources = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    sources.add(rs.getString("source"));
                }
            }
        }
        return sources;
    }

    private Lead mapRow(ResultSet rs) throws SQLException {
        long rawAssigned = rs.getLong("assigned_to");
        Long assignedTo = rs.wasNull() ? null : rawAssigned;
        return new Lead(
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
        );
    }
}
