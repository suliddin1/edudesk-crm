package az.edudesk.service;

import az.edudesk.db.DatabaseManager;
import az.edudesk.db.DatabaseSeeder;
import az.edudesk.db.MigrationRunner;
import az.edudesk.model.ExecutiveAnalyticsReport;
import az.edudesk.repository.ExecutiveAnalyticsRepository;
import az.edudesk.repository.UserRepository;
import az.edudesk.security.SessionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExecutiveAnalyticsServiceTest {

    private AuthService authService;
    private ExecutiveAnalyticsService service;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws Exception {
        DatabaseManager db = DatabaseManager.forFile(tempDir.resolve("exec_analytics_service_test.db"));
        new MigrationRunner(db).migrate();
        new DatabaseSeeder(db).seedIfEmpty();

        SessionManager sessionManager = new SessionManager();
        authService = new AuthService(new UserRepository(db), sessionManager);
        service = new ExecutiveAnalyticsService(new ExecutiveAnalyticsRepository(db), sessionManager);
    }

    @Test
    void loadsReportAndExportsCsvAndPrintableHtmlForAdmin(@TempDir Path tempDir) throws Exception {
        authService.login("admin@edudesk.az", "admin123");

        ExecutiveAnalyticsReport report = service.loadCurrentBranchReport("2026-12");
        assertEquals(532.0, report.monthlyRevenueAzn());
        assertEquals(745.0, report.monthlyExpensesAzn());
        assertEquals(-213.0, report.netProfitAzn());

        Path csvFile = service.exportReportCsv("2026-12", tempDir.resolve("executive_2026_12.csv"));
        String csv = Files.readString(csvFile, StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF"), "CSV should include UTF-8 BOM for Excel");
        assertTrue(csv.contains("Monthly Revenue (AZN),532.00"));
        assertTrue(csv.contains("JAVA-2026-A"));

        Path htmlFile = service.exportPrintableHtml("2026-12", tempDir.resolve("executive_2026_12.html"));
        String html = Files.readString(htmlFile, StandardCharsets.UTF_8);
        assertTrue(html.contains("<!DOCTYPE html>"));
        assertTrue(html.contains("532.00 AZN"));
        assertTrue(html.contains("JAVA-2026-A"));
    }

    @Test
    void deniesNonExecutiveRolesAndValidatesBillingMonthFormat() throws Exception {
        authService.login("aynur.aliyeva@edudesk.az", "teacher123");
        assertThrows(SecurityException.class, () -> service.loadCurrentBranchReport("2026-12"));

        authService.logout();
        authService.login("reshad.hasanov@mail.az", "parent123");
        assertThrows(SecurityException.class, () -> service.loadCurrentBranchReport("2026-12"));

        authService.logout();
        authService.login("admin@edudesk.az", "admin123");
        assertThrows(IllegalArgumentException.class, () -> service.loadCurrentBranchReport("2026/12"));
    }
}
