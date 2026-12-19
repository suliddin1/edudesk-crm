package az.edudesk.service;

import az.edudesk.model.DebtOverview;
import az.edudesk.model.DebtStatus;
import az.edudesk.model.NotificationChannel;
import az.edudesk.model.Role;
import az.edudesk.model.StudentDebtRecord;
import az.edudesk.model.User;
import az.edudesk.repository.DebtRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Branch-scoped debt tracking service computing monthly tuition balances, overdue days,
 * collection rates, and RBAC-gated single or 1-click bulk debt reminders (WhatsApp / SMS).
 */
public final class DebtService {

    public static final int DEFAULT_DUE_DAY_OF_MONTH = 10;

    public record BulkReminderResult(int targetedDebtors, int notificationsQueued, double totalDebtCoveredAzn) {
    }

    private final DebtRepository debtRepository;
    private final SessionManager sessionManager;
    private final Clock clock;
    private final int dueDayOfMonth;

    public DebtService(DebtRepository debtRepository, SessionManager sessionManager) {
        this(debtRepository, sessionManager, Clock.systemDefaultZone(), DEFAULT_DUE_DAY_OF_MONTH);
    }

    public DebtService(
            DebtRepository debtRepository,
            SessionManager sessionManager,
            Clock clock,
            int dueDayOfMonth
    ) {
        this.debtRepository = Objects.requireNonNull(debtRepository, "debtRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        if (dueDayOfMonth < 1 || dueDayOfMonth > 28) {
            throw new IllegalArgumentException("dueDayOfMonth must be between 1 and 28");
        }
        this.dueDayOfMonth = dueDayOfMonth;
    }

    public boolean canSendReminders() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public List<StudentDebtRecord> listMonthlyBalances(
            YearMonth billingMonth,
            boolean debtorsOnly,
            boolean overdueOnly,
            String searchQuery
    ) throws SQLException {
        sessionManager.requireCurrentUser();
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");

        List<StudentDebtRecord> all = debtRepository.findBranchEnrollmentBalances(
                sessionManager.getActiveBranchId(),
                billingMonth,
                LocalDate.now(clock),
                dueDayOfMonth
        );

        String needle = (searchQuery == null || searchQuery.isBlank())
                ? null
                : searchQuery.trim().toLowerCase(Locale.ROOT);

        return all.stream()
                .filter(r -> !debtorsOnly || r.hasDebt())
                .filter(r -> !overdueOnly || r.status() == DebtStatus.OVERDUE)
                .filter(r -> matchesSearch(r, needle))
                .toList();
    }

    public DebtOverview getDebtOverview(YearMonth billingMonth) throws SQLException {
        sessionManager.requireCurrentUser();
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");

        List<StudentDebtRecord> all = debtRepository.findBranchEnrollmentBalances(
                sessionManager.getActiveBranchId(),
                billingMonth,
                LocalDate.now(clock),
                dueDayOfMonth
        );
        return DebtOverview.fromRecords(billingMonth.toString(), all);
    }

    public boolean sendDebtReminder(
            YearMonth billingMonth,
            long studentId,
            long groupId,
            NotificationChannel channel
    ) throws SQLException {
        requireFinanceWritePermission();
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        Objects.requireNonNull(channel, "channel must not be null");

        long branchId = sessionManager.getActiveBranchId();
        StudentDebtRecord target = debtRepository.findBranchEnrollmentBalances(
                        branchId, billingMonth, LocalDate.now(clock), dueDayOfMonth
                ).stream()
                .filter(r -> r.studentId() == studentId && r.groupId() == groupId)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Active enrollment not found for student #" + studentId + " in group #" + groupId));

        if (!target.hasDebt()) {
            throw new IllegalStateException("Student has no remaining debt for " + billingMonth);
        }
        return debtRepository.queueDebtReminders(branchId, List.of(target), channel) > 0;
    }

    public BulkReminderResult sendBulkReminders(
            YearMonth billingMonth,
            boolean overdueOnly,
            NotificationChannel channel
    ) throws SQLException {
        requireFinanceWritePermission();
        Objects.requireNonNull(billingMonth, "billingMonth must not be null");
        Objects.requireNonNull(channel, "channel must not be null");

        long branchId = sessionManager.getActiveBranchId();
        List<StudentDebtRecord> targets = debtRepository.findBranchEnrollmentBalances(
                        branchId, billingMonth, LocalDate.now(clock), dueDayOfMonth
                ).stream()
                .filter(StudentDebtRecord::hasDebt)
                .filter(r -> !overdueOnly || r.status() == DebtStatus.OVERDUE)
                .toList();

        if (targets.isEmpty()) {
            return new BulkReminderResult(0, 0, 0.0);
        }
        int queued = debtRepository.queueDebtReminders(branchId, targets, channel);
        double covered = Math.round(targets.stream().mapToDouble(StudentDebtRecord::remainingDebtAzn).sum() * 100.0) / 100.0;
        return new BulkReminderResult(targets.size(), queued, covered);
    }

    private boolean matchesSearch(StudentDebtRecord r, String needle) {
        if (needle == null) {
            return true;
        }
        return r.studentName().toLowerCase(Locale.ROOT).contains(needle)
                || r.groupName().toLowerCase(Locale.ROOT).contains(needle)
                || (r.parentName() != null && r.parentName().toLowerCase(Locale.ROOT).contains(needle))
                || (r.parentPhone() != null && r.parentPhone().toLowerCase(Locale.ROOT).contains(needle));
    }

    private void requireFinanceWritePermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can send payment debt reminders");
        }
    }
}
