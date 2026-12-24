package az.edudesk.db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Lightweight transactional SQL migration runner for SQLite.
 * Tracks applied migration versions in {@code schema_migrations} so migrations run once and idempotently.
 */
public final class MigrationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(MigrationRunner.class);

    private static final List<Migration> DEFAULT_MIGRATIONS = List.of(
            new Migration(1, "V1__core_schema.sql", "/db/migration/V1__core_schema.sql"),
            new Migration(2, "V2__operational_schema.sql", "/db/migration/V2__operational_schema.sql"),
            new Migration(3, "V3__expenses_schema.sql", "/db/migration/V3__expenses_schema.sql"),
            new Migration(4, "V4__kindergarten_daily_reports.sql", "/db/migration/V4__kindergarten_daily_reports.sql"),
            new Migration(5, "V5__audit_logs_schema.sql", "/db/migration/V5__audit_logs_schema.sql")
    );

    public record Migration(int version, String name, String resourcePath) {
    }

    private final DatabaseManager databaseManager;
    private final List<Migration> migrations;

    public MigrationRunner(DatabaseManager databaseManager) {
        this(databaseManager, DEFAULT_MIGRATIONS);
    }

    public MigrationRunner(DatabaseManager databaseManager, List<Migration> migrations) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
        this.migrations = List.copyOf(Objects.requireNonNull(migrations, "migrations must not be null"));
    }

    /**
     * Applies all pending migrations in ascending version order.
     *
     * @return number of newly applied migrations
     */
    public int migrate() throws SQLException {
        try (Connection conn = databaseManager.getConnection()) {
            ensureMigrationsTable(conn);
            Set<Integer> applied = loadAppliedVersions(conn);

            int appliedCount = 0;
            for (Migration migration : migrations) {
                if (applied.contains(migration.version())) {
                    continue;
                }
                applyMigration(conn, migration);
                appliedCount++;
            }
            return appliedCount;
        }
    }

    private void ensureMigrationsTable(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS schema_migrations (
                        version INTEGER PRIMARY KEY,
                        name TEXT NOT NULL,
                        applied_at TEXT NOT NULL
                    );
                    """);
        }
    }

    private Set<Integer> loadAppliedVersions(Connection conn) throws SQLException {
        Set<Integer> versions = new HashSet<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT version FROM schema_migrations")) {
            while (rs.next()) {
                versions.add(rs.getInt("version"));
            }
        }
        return versions;
    }

    private void applyMigration(Connection conn, Migration migration) throws SQLException {
        String sql = readResource(migration.resourcePath());
        List<String> statements = splitStatements(sql);

        boolean originalAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            try (Statement stmt = conn.createStatement()) {
                for (String statement : statements) {
                    stmt.execute(statement);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO schema_migrations (version, name, applied_at) VALUES (?, ?, ?)")) {
                ps.setInt(1, migration.version());
                ps.setString(2, migration.name());
                ps.setString(3, Instant.now().toString());
                ps.executeUpdate();
            }
            conn.commit();
            LOGGER.info("Applied database migration V{}: {}", migration.version(), migration.name());
        } catch (SQLException e) {
            conn.rollback();
            throw new SQLException("Failed to apply migration " + migration.name(), e);
        } finally {
            conn.setAutoCommit(originalAutoCommit);
        }
    }

    private String readResource(String resourcePath) {
        try (InputStream stream = MigrationRunner.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new IllegalStateException("Migration resource not found: " + resourcePath);
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                return reader.lines().collect(Collectors.joining("\n"));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read migration resource: " + resourcePath, e);
        }
    }

    static List<String> splitStatements(String sql) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : sql.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                continue;
            }
            current.append(line).append('\n');
            if (trimmed.endsWith(";")) {
                String statement = current.toString().trim();
                if (!statement.isEmpty()) {
                    result.add(statement);
                }
                current.setLength(0);
            }
        }
        String trailing = current.toString().trim();
        if (!trailing.isEmpty()) {
            result.add(trailing);
        }
        return result;
    }
}
