package az.edudesk.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Manages SQLite JDBC connections for EduDesk CRM.
 * Ensures foreign keys are enabled on every connection and configures WAL mode for file databases.
 */
public final class DatabaseManager {

    private static final String DEFAULT_DB_PATH = "data/edudesk.db";

    private final String jdbcUrl;
    private final boolean inMemory;

    private DatabaseManager(String jdbcUrl, boolean inMemory) {
        this.jdbcUrl = Objects.requireNonNull(jdbcUrl, "jdbcUrl must not be null");
        this.inMemory = inMemory;
    }

    public static DatabaseManager forDefaultFile() {
        return forFile(Path.of(DEFAULT_DB_PATH));
    }

    public static DatabaseManager forFile(Path dbFile) {
        Objects.requireNonNull(dbFile, "dbFile must not be null");
        Path parent = dbFile.toAbsolutePath().getParent();
        if (parent != null) {
            try {
                Files.createDirectories(parent);
            } catch (IOException e) {
                throw new IllegalStateException("Failed to create database directory: " + parent, e);
            }
        }
        return new DatabaseManager("jdbc:sqlite:" + dbFile.toAbsolutePath(), false);
    }

    public static DatabaseManager forInMemory(String name) {
        String safeName = (name == null || name.isBlank()) ? "edudesk_test" : name.trim();
        return new DatabaseManager("jdbc:sqlite:file:" + safeName + "?mode=memory&cache=shared", true);
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public boolean isInMemory() {
        return inMemory;
    }

    public Connection getConnection() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        configureConnection(connection);
        return connection;
    }

    private void configureConnection(Connection connection) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON;");
            stmt.execute("PRAGMA busy_timeout = 5000;");
            if (!inMemory) {
                stmt.execute("PRAGMA journal_mode = WAL;");
            }
        }
    }
}
