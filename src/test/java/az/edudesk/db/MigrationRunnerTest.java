package az.edudesk.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MigrationRunnerTest {

    @Test
    void appliesAllMigrationsIdempotently(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("migration_test.db"));
        MigrationRunner runner = new MigrationRunner(db);

        assertEquals(5, runner.migrate());
        assertEquals(0, runner.migrate(), "Re-running migrations must be a no-op");

        Set<String> tables = new HashSet<>();
        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'")) {
            while (rs.next()) {
                tables.add(rs.getString("name"));
            }
        }

        assertTrue(tables.containsAll(Set.of(
                "schema_migrations",
                "branches",
                "users",
                "subjects",
                "rooms",
                "teachers",
                "study_groups",
                "students",
                "group_enrollments",
                "schedules",
                "attendance",
                "payments",
                "payroll",
                "expenses",
                "exams",
                "exam_results",
                "leads",
                "lead_activities",
                "notifications",
                "messages",
                "kindergarten_daily_reports",
                "audit_logs"
        )));
    }

    @Test
    void enforcesForeignKeysOnStudentsTable(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("fk_test.db"));
        new MigrationRunner(db).migrate();

        try (Connection conn = db.getConnection();
             Statement stmt = conn.createStatement()) {
            assertThrows(SQLException.class, () -> stmt.executeUpdate("""
                    INSERT INTO students (branch_id, full_name, parent_phone, qr_token)
                    VALUES (9999, 'Aysel Məmmədova', '+994501112233', 'QR-TEST-001')
                    """));
        }
    }
}
