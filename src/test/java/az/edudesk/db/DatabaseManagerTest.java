package az.edudesk.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseManagerTest {

    @Test
    void enablesForeignKeysOnInMemoryConnection() throws Exception {
        DatabaseManager db = DatabaseManager.forInMemory("db_mgr_test_fk");
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA foreign_keys;")) {
            assertTrue(rs.next());
            assertEquals(1, rs.getInt(1));
        }
    }

    @Test
    void createsParentDirectoriesAndWalModeForFileDatabase(@TempDir Path tempDir) throws Exception {
        Path dbPath = tempDir.resolve("nested/dir/edudesk.db");
        DatabaseManager db = DatabaseManager.forFile(dbPath);
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA journal_mode;")) {
            assertTrue(Files.exists(dbPath));
            assertTrue(rs.next());
            assertEquals("wal", rs.getString(1).toLowerCase());
        }
    }
}
