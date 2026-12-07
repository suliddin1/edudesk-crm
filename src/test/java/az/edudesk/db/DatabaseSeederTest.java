package az.edudesk.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseSeederTest {

    @Test
    void seedsRealisticDemoDatasetIdempotently(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("seeder_test.db"));
        new MigrationRunner(db).migrate();

        DatabaseSeeder seeder = new DatabaseSeeder(db);
        assertTrue(seeder.seedIfEmpty());
        assertFalse(seeder.seedIfEmpty(), "Second call must not duplicate data");

        try (Connection conn = db.getConnection()) {
            assertEquals(2, count(conn, "branches"));
            assertEquals(3, count(conn, "users"));
            assertEquals(3, count(conn, "students"));
            assertEquals(2, count(conn, "teachers"));
            assertEquals(2, count(conn, "study_groups"));
            assertEquals(3, count(conn, "schedules"));
            assertEquals(2, count(conn, "attendance"));
            assertEquals(2, count(conn, "payments"));
            assertEquals(2, count(conn, "exam_results"));
            assertEquals(2, count(conn, "leads"));
            assertEquals(1, count(conn, "notifications"));
            assertEquals(1, count(conn, "messages"));
        }
    }

    private int count(Connection conn, String table) throws Exception {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM " + table)) {
            assertTrue(rs.next());
            return rs.getInt(1);
        }
    }
}
