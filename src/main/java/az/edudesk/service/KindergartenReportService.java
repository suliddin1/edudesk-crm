package az.edudesk.service;

import az.edudesk.config.BrandConfig;
import az.edudesk.model.Branch;
import az.edudesk.model.CenterType;
import az.edudesk.model.ChildMood;
import az.edudesk.model.KindergartenDailyReport;
import az.edudesk.model.MealStatus;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.BranchRepository;
import az.edudesk.repository.KindergartenReportRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Service layer for Kindergarten Mode (Bağça Rejimi) daily care & activity reports
 * with RBAC validation, daily branch KPI aggregation, and WhatsApp parent alert queuing.
 */
public final class KindergartenReportService {

    public record DailyReportSaveResult(KindergartenDailyReport report, boolean parentNotified) {
    }

    public record KindergartenDailySummary(
            LocalDate date,
            int totalReports,
            int fullMealCount,
            double averageNapMinutes,
            int happyOrCalmCount
    ) {
    }

    private final KindergartenReportRepository repository;
    private final BranchRepository branchRepository;
    private final SessionManager sessionManager;

    public KindergartenReportService(
            KindergartenReportRepository repository,
            BranchRepository branchRepository,
            SessionManager sessionManager
    ) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.branchRepository = Objects.requireNonNull(branchRepository, "branchRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public Optional<Branch> getActiveBranch() throws SQLException {
        sessionManager.requireCurrentUser();
        return branchRepository.findById(sessionManager.getActiveBranchId());
    }

    public boolean isActiveBranchKindergarten() throws SQLException {
        return getActiveBranch()
                .map(b -> b.centerType() == CenterType.KINDERGARTEN)
                .orElse(false);
    }

    public DailyReportSaveResult saveDailyReport(
            long studentId,
            LocalDate reportDate,
            MealStatus mealStatus,
            String mealNotes,
            int napMinutes,
            String napNotes,
            ChildMood mood,
            String activitiesSummary,
            String teacherNotes,
            boolean notifyParent
    ) throws SQLException {
        User actor = requireStaffRole();
        if (studentId <= 0) {
            throw new IllegalArgumentException("Valid student ID is required");
        }
        if (reportDate == null) {
            throw new IllegalArgumentException("Report date is required");
        }
        if (mealStatus == null) {
            throw new IllegalArgumentException("Meal status is required");
        }
        if (mood == null) {
            throw new IllegalArgumentException("Child mood is required");
        }
        if (napMinutes < 0 || napMinutes > 600) {
            throw new IllegalArgumentException("Nap minutes must be between 0 and 600");
        }

        long branchId = sessionManager.getActiveBranchId();
        KindergartenDailyReport report = repository.upsertReport(
                branchId,
                studentId,
                reportDate,
                mealStatus,
                mealNotes,
                napMinutes,
                napNotes,
                mood,
                activitiesSummary,
                teacherNotes,
                actor.id()
        );

        boolean parentNotified = false;
        if (notifyParent) {
            String message = formatWhatsAppSummary(report);
            parentNotified = repository.queueParentDailyReportNotification(branchId, report, message);
        }
        return new DailyReportSaveResult(report, parentNotified);
    }

    public List<KindergartenDailyReport> listReportsForDate(LocalDate reportDate) throws SQLException {
        requireStaffRole();
        LocalDate effectiveDate = reportDate == null ? LocalDate.now() : reportDate;
        return repository.findByBranchAndDate(sessionManager.getActiveBranchId(), effectiveDate);
    }

    public KindergartenDailySummary summarizeForDate(LocalDate reportDate) throws SQLException {
        List<KindergartenDailyReport> reports = listReportsForDate(reportDate);
        LocalDate effectiveDate = reportDate == null ? LocalDate.now() : reportDate;
        if (reports.isEmpty()) {
            return new KindergartenDailySummary(effectiveDate, 0, 0, 0.0, 0);
        }
        int fullMeals = 0;
        int happyOrCalm = 0;
        int totalNap = 0;
        for (KindergartenDailyReport r : reports) {
            if (r.mealStatus() == MealStatus.FULL) {
                fullMeals++;
            }
            if (r.mood() == ChildMood.HAPPY || r.mood() == ChildMood.CALM) {
                happyOrCalm++;
            }
            totalNap += r.napMinutes();
        }
        double avgNap = Math.round((totalNap * 10.0) / reports.size()) / 10.0;
        return new KindergartenDailySummary(effectiveDate, reports.size(), fullMeals, avgNap, happyOrCalm);
    }

    public List<KindergartenDailyReport> listStudentHistory(long studentId, int limit) throws SQLException {
        sessionManager.requireCurrentUser();
        if (studentId <= 0) {
            throw new IllegalArgumentException("Valid student ID is required");
        }
        return repository.findByStudent(sessionManager.getActiveBranchId(), studentId, limit);
    }

    public static String formatWhatsAppSummary(KindergartenDailyReport report) {
        Objects.requireNonNull(report, "report must not be null");
        String mealAz = switch (report.mealStatus()) {
            case FULL -> "Tam yedi";
            case PARTIAL -> "Yarımçıq yedi";
            case MINIMAL -> "Az yedi";
            case SKIPPED -> "Yemədi";
        };
        String moodAz = switch (report.mood()) {
            case HAPPY -> "Şən";
            case CALM -> "Sakit";
            case TIRED -> "Yorğun";
            case FUSSY -> "Narahat";
        };
        StringBuilder sb = new StringBuilder();
        sb.append(BrandConfig.get().getAppName())
                .append(" — Gündəlik Bağça Hesabatı (")
                .append(report.reportDate())
                .append(")\n");
        sb.append("Uşaq: ").append(report.studentName()).append('\n');
        sb.append("Qidalanma: ").append(mealAz);
        if (!report.mealNotes().isBlank()) {
            sb.append(" (").append(report.mealNotes()).append(')');
        }
        sb.append('\n');
        sb.append("Yuxu: ").append(report.napMinutes()).append(" dəq");
        if (!report.napNotes().isBlank()) {
            sb.append(" (").append(report.napNotes()).append(')');
        }
        sb.append('\n');
        sb.append("Əhval-ruhiyyə: ").append(moodAz);
        if (!report.activitiesSummary().isBlank()) {
            sb.append("\nFəaliyyətlər: ").append(report.activitiesSummary());
        }
        if (!report.teacherNotes().isBlank()) {
            sb.append("\nMüəllim qeydi: ").append(report.teacherNotes());
        }
        return sb.toString();
    }

    private User requireStaffRole() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER && user.role() != Role.TEACHER) {
            throw new SecurityException("Only ADMIN, MANAGER, or TEACHER can manage kindergarten daily reports");
        }
        return user;
    }
}
