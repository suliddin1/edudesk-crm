package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.Role;
import az.edudesk.model.User;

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
 * SQLite repository for {@link User} persistence and authentication lookups.
 */
public final class UserRepository {

    private final DatabaseManager databaseManager;

    public UserRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<User> findAll() throws SQLException {
        String sql = """
                SELECT id, branch_id, full_name, email, phone, password_hash, role, is_active
                FROM users
                ORDER BY branch_id ASC, id ASC
                """;
        List<User> users = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                users.add(mapRow(rs));
            }
        }
        return users;
    }

    public List<User> findByBranch(long branchId) throws SQLException {
        String sql = """
                SELECT id, branch_id, full_name, email, phone, password_hash, role, is_active
                FROM users
                WHERE branch_id = ?
                ORDER BY id ASC
                """;
        List<User> users = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    users.add(mapRow(rs));
                }
            }
        }
        return users;
    }

    public Optional<User> findByEmail(String email) throws SQLException {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        String sql = """
                SELECT id, branch_id, full_name, email, phone, password_hash, role, is_active
                FROM users
                WHERE LOWER(email) = LOWER(?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Optional<User> findById(long id) throws SQLException {
        String sql = """
                SELECT id, branch_id, full_name, email, phone, password_hash, role, is_active
                FROM users
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public User save(User user) throws SQLException {
        Objects.requireNonNull(user, "user must not be null");
        String sql = """
                INSERT INTO users (branch_id, full_name, email, phone, password_hash, role, is_active)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, user.branchId());
            ps.setString(2, user.fullName());
            ps.setString(3, user.email().trim().toLowerCase());
            ps.setString(4, user.phone());
            ps.setString(5, user.passwordHash());
            ps.setString(6, user.role().name());
            ps.setInt(7, user.active() ? 1 : 0);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long id = keys.getLong(1);
                    return new User(id, user.branchId(), user.fullName(), user.email().trim().toLowerCase(),
                            user.phone(), user.passwordHash(), user.role(), user.active());
                }
            }
            throw new SQLException("Failed to retrieve generated user ID");
        }
    }

    public boolean updateRoleAndStatus(long userId, long branchId, Role role, boolean active) throws SQLException {
        Objects.requireNonNull(role, "role must not be null");
        String sql = "UPDATE users SET branch_id = ?, role = ?, is_active = ? WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, branchId);
            ps.setString(2, role.name());
            ps.setInt(3, active ? 1 : 0);
            ps.setLong(4, userId);
            return ps.executeUpdate() > 0;
        }
    }

    public void updatePasswordHash(long userId, String newPasswordHash) throws SQLException {
        String sql = "UPDATE users SET password_hash = ? WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newPasswordHash);
            ps.setLong(2, userId);
            ps.executeUpdate();
        }
    }

    private User mapRow(ResultSet rs) throws SQLException {
        return new User(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("password_hash"),
                Role.valueOf(rs.getString("role")),
                rs.getInt("is_active") == 1
        );
    }
}
