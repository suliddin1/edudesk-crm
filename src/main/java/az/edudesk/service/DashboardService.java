package az.edudesk.service;

import az.edudesk.model.DashboardMetrics;
import az.edudesk.repository.DashboardRepository;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Business service providing branch dashboard snapshots using an injectable {@link Clock}
 * for deterministic date/month calculations and testing.
 */
public final class DashboardService {

    private final DashboardRepository dashboardRepository;
    private final Clock clock;

    public DashboardService(DashboardRepository dashboardRepository) {
        this(dashboardRepository, Clock.systemDefaultZone());
    }

    public DashboardService(DashboardRepository dashboardRepository, Clock clock) {
        this.dashboardRepository = Objects.requireNonNull(dashboardRepository, "dashboardRepository must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public DashboardMetrics getCurrentSnapshot(long branchId) throws SQLException {
        LocalDate today = LocalDate.now(clock);
        String billingMonth = YearMonth.from(today).toString();
        int dayOfWeek = today.getDayOfWeek().getValue();
        return dashboardRepository.loadBranchMetrics(branchId, billingMonth, dayOfWeek);
    }

    public DashboardMetrics getSnapshotForDate(long branchId, LocalDate date) throws SQLException {
        Objects.requireNonNull(date, "date must not be null");
        return dashboardRepository.loadBranchMetrics(
                branchId,
                YearMonth.from(date).toString(),
                date.getDayOfWeek().getValue()
        );
    }
}
