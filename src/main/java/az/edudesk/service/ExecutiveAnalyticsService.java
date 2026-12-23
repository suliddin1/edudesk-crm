package az.edudesk.service;

import az.edudesk.model.ExecutiveAnalyticsReport;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.ExecutiveAnalyticsRepository;
import az.edudesk.security.SessionManager;
import az.edudesk.util.ExecutiveReportExporter;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.Objects;

/**
 * RBAC-protected service for Executive Analytics & Reports (ADMIN & MANAGER only),
 * providing live SQLite analytics snapshots plus CSV and print-ready HTML/PDF exports.
 */
public final class ExecutiveAnalyticsService {

    private final ExecutiveAnalyticsRepository repository;
    private final SessionManager sessionManager;

    public ExecutiveAnalyticsService(ExecutiveAnalyticsRepository repository, SessionManager sessionManager) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public ExecutiveAnalyticsReport loadCurrentBranchReport(String billingMonth) throws SQLException {
        requireExecutiveRole();
        String month = normalizeBillingMonth(billingMonth);
        return repository.loadExecutiveReport(sessionManager.getActiveBranchId(), month);
    }

    public Path exportReportCsv(String billingMonth, Path outputPath) throws SQLException, IOException {
        ExecutiveAnalyticsReport report = loadCurrentBranchReport(billingMonth);
        return ExecutiveReportExporter.exportCsvToFile(report, outputPath);
    }

    public Path exportPrintableHtml(String billingMonth, Path outputPath) throws SQLException, IOException {
        ExecutiveAnalyticsReport report = loadCurrentBranchReport(billingMonth);
        return ExecutiveReportExporter.exportHtmlToFile(report, outputPath);
    }

    private String normalizeBillingMonth(String billingMonth) {
        if (billingMonth == null || billingMonth.isBlank()) {
            return YearMonth.now().toString();
        }
        String trimmed = billingMonth.trim();
        if (!trimmed.matches("\\d{4}-\\d{2}")) {
            throw new IllegalArgumentException("Billing month must be in YYYY-MM format");
        }
        return trimmed;
    }

    private void requireExecutiveRole() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER can access executive analytics and reports");
        }
    }
}
