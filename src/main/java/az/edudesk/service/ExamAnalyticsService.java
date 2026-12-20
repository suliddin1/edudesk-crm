package az.edudesk.service;

import az.edudesk.model.GroupExamBenchmark;
import az.edudesk.model.LeaderboardEntry;
import az.edudesk.model.StudentProgressPoint;
import az.edudesk.repository.ExamAnalyticsRepository;
import az.edudesk.security.SessionManager;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;

/**
 * Branch-scoped exam analytics service providing student progress trajectories,
 * ranked leaderboards, study group benchmarks, and at-risk student detection.
 */
public final class ExamAnalyticsService {

    public static final double DEFAULT_AT_RISK_THRESHOLD_PCT = 61.0;

    public record StudentProgressReport(
            long studentId,
            List<StudentProgressPoint> points,
            double averagePct,
            double latestPct,
            double trendDeltaPct,
            int aboveGroupAvgCount
    ) {
        public boolean hasData() {
            return points != null && !points.isEmpty();
        }
    }

    private final ExamAnalyticsRepository analyticsRepository;
    private final SessionManager sessionManager;

    public ExamAnalyticsService(ExamAnalyticsRepository analyticsRepository, SessionManager sessionManager) {
        this.analyticsRepository = Objects.requireNonNull(analyticsRepository, "analyticsRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public StudentProgressReport getStudentProgress(long studentId, Long groupIdFilter) throws SQLException {
        sessionManager.requireCurrentUser();
        List<StudentProgressPoint> points = analyticsRepository.findStudentProgress(
                sessionManager.getActiveBranchId(), studentId, groupIdFilter
        );
        if (points.isEmpty()) {
            return new StudentProgressReport(studentId, List.of(), 0.0, 0.0, 0.0, 0);
        }
        double sum = 0.0;
        int aboveCount = 0;
        for (StudentProgressPoint p : points) {
            sum += p.studentPct();
            if (p.studentPct() >= p.groupAveragePct()) {
                aboveCount++;
            }
        }
        double avg = round1(sum / points.size());
        double first = points.get(0).studentPct();
        double latest = points.get(points.size() - 1).studentPct();
        double delta = points.size() <= 1 ? 0.0 : round1(latest - first);

        return new StudentProgressReport(studentId, points, avg, latest, delta, aboveCount);
    }

    public List<LeaderboardEntry> getLeaderboard(Long groupIdFilter, int limit) throws SQLException {
        sessionManager.requireCurrentUser();
        return analyticsRepository.buildLeaderboard(sessionManager.getActiveBranchId(), groupIdFilter, limit);
    }

    public List<GroupExamBenchmark> getGroupBenchmarks() throws SQLException {
        sessionManager.requireCurrentUser();
        return analyticsRepository.findGroupBenchmarks(sessionManager.getActiveBranchId());
    }

    public List<LeaderboardEntry> findAtRiskStudents(Long groupIdFilter, double thresholdPct) throws SQLException {
        sessionManager.requireCurrentUser();
        double safeThreshold = Math.max(0.0, Math.min(100.0, thresholdPct));
        return analyticsRepository.buildLeaderboard(sessionManager.getActiveBranchId(), groupIdFilter, 500)
                .stream()
                .filter(entry -> entry.averagePct() < safeThreshold)
                .toList();
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
