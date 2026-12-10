package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.Branch;
import az.edudesk.model.CenterType;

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
 * SQLite repository for managing education centre, course, and kindergarten branches.
 */
public final class BranchRepository {

    private final DatabaseManager databaseManager;

    public BranchRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<Branch> findAll() throws SQLException {
        return queryList("SELECT id, name, center_type, address, phone, is_active FROM branches ORDER BY id ASC");
    }

    public List<Branch> findAllActive() throws SQLException {
        return queryList("SELECT id, name, center_type, address, phone, is_active FROM branches WHERE is_active = 1 ORDER BY id ASC");
    }

    public Optional<Branch> findById(long id) throws SQLException {
        String sql = "SELECT id, name, center_type, address, phone, is_active FROM branches WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Branch create(Branch branch) throws SQLException {
        Objects.requireNonNull(branch, "branch must not be null");
        String sql = "INSERT INTO branches (name, center_type, address, phone, is_active) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, branch.name().trim());
            ps.setString(2, branch.centerType().name());
            ps.setString(3, branch.address());
            ps.setString(4, branch.phone());
            ps.setInt(5, branch.active() ? 1 : 0);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return new Branch(id, branch.name().trim(), branch.centerType(),
                            branch.address(), branch.phone(), branch.active());
                }
            }
            throw new SQLException("Failed to retrieve generated branch ID");
        }
    }

    public boolean update(Branch branch) throws SQLException {
        Objects.requireNonNull(branch, "branch must not be null");
        String sql = """
                UPDATE branches
                SET name = ?, center_type = ?, address = ?, phone = ?, is_active = ?
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, branch.name().trim());
            ps.setString(2, branch.centerType().name());
            ps.setString(3, branch.address());
            ps.setString(4, branch.phone());
            ps.setInt(5, branch.active() ? 1 : 0);
            ps.setLong(6, branch.id());
            return ps.executeUpdate() > 0;
        }
    }

    private List<Branch> queryList(String sql) throws SQLException {
        List<Branch> list = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    private Branch mapRow(ResultSet rs) throws SQLException {
        return new Branch(
                rs.getLong("id"),
                rs.getString("name"),
                CenterType.valueOf(rs.getString("center_type")),
                rs.getString("address"),
                rs.getString("phone"),
                rs.getInt("is_active") == 1
        );
    }
}
