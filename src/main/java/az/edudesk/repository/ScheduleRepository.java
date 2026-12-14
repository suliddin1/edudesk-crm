package az.edudesk.repository;

import az.edudesk.db.DatabaseManager;
import az.edudesk.model.ScheduleEntry;
import az.edudesk.model.ScheduleSlot;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite repository for recurring weekly timetable slots ({@code schedules}).
 */
public final class ScheduleRepository {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final DatabaseManager databaseManager;

    public ScheduleRepository(DatabaseManager databaseManager) {
        this.databaseManager = Objects.requireNonNull(databaseManager, "databaseManager must not be null");
    }

    public List<ScheduleEntry> findByBranch(
            long branchId,
            Integer dayOfWeekFilter,
            Long groupIdFilter,
            Long teacherIdFilter,
            Long roomIdFilter
    ) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT s.id, s.branch_id, s.group_id, s.teacher_id, s.room_id,
                       s.day_of_week, s.start_time, s.end_time, s.is_active,
                       g.name AS group_name,
                       sub.name AS subject_name,
                       t.full_name AS teacher_name,
                       r.name AS room_name
                FROM schedules s
                JOIN study_groups g ON g.id = s.group_id
                JOIN subjects sub ON sub.id = g.subject_id
                JOIN teachers t ON t.id = s.teacher_id
                JOIN rooms r ON r.id = s.room_id
                WHERE s.branch_id = ? AND s.is_active = 1
                """);

        List<Object> params = new ArrayList<>();
        params.add(branchId);

        if (dayOfWeekFilter != null) {
            sql.append(" AND s.day_of_week = ?");
            params.add(dayOfWeekFilter);
        }
        if (groupIdFilter != null) {
            sql.append(" AND s.group_id = ?");
            params.add(groupIdFilter);
        }
        if (teacherIdFilter != null) {
            sql.append(" AND s.teacher_id = ?");
            params.add(teacherIdFilter);
        }
        if (roomIdFilter != null) {
            sql.append(" AND s.room_id = ?");
            params.add(roomIdFilter);
        }
        sql.append(" ORDER BY s.day_of_week ASC, s.start_time ASC");

        List<ScheduleEntry> entries = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    entries.add(mapEntry(rs));
                }
            }
        }
        return entries;
    }

    public List<ScheduleEntry> findActiveEntriesForDay(long branchId, int dayOfWeek) throws SQLException {
        return findByBranch(branchId, dayOfWeek, null, null, null);
    }

    public Optional<ScheduleSlot> findById(long scheduleId) throws SQLException {
        String sql = """
                SELECT id, branch_id, group_id, teacher_id, room_id,
                       day_of_week, start_time, end_time, is_active
                FROM schedules
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, scheduleId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapSlot(rs)) : Optional.empty();
            }
        }
    }

    public ScheduleSlot create(ScheduleSlot slot) throws SQLException {
        Objects.requireNonNull(slot, "slot must not be null");
        String sql = """
                INSERT INTO schedules (
                    branch_id, group_id, teacher_id, room_id, day_of_week, start_time, end_time, is_active
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, slot.branchId());
            ps.setLong(2, slot.groupId());
            ps.setLong(3, slot.teacherId());
            ps.setLong(4, slot.roomId());
            ps.setInt(5, slot.dayOfWeek());
            ps.setString(6, slot.startTime().format(TIME_FMT));
            ps.setString(7, slot.endTime().format(TIME_FMT));
            ps.setInt(8, slot.active() ? 1 : 0);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return new ScheduleSlot(
                            keys.getLong(1), slot.branchId(), slot.groupId(), slot.teacherId(),
                            slot.roomId(), slot.dayOfWeek(), slot.startTime(), slot.endTime(), slot.active()
                    );
                }
            }
            throw new SQLException("Failed to retrieve generated schedule ID");
        }
    }

    public boolean update(ScheduleSlot slot) throws SQLException {
        Objects.requireNonNull(slot, "slot must not be null");
        String sql = """
                UPDATE schedules
                SET group_id = ?, teacher_id = ?, room_id = ?, day_of_week = ?,
                    start_time = ?, end_time = ?, is_active = ?
                WHERE id = ?
                """;
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, slot.groupId());
            ps.setLong(2, slot.teacherId());
            ps.setLong(3, slot.roomId());
            ps.setInt(4, slot.dayOfWeek());
            ps.setString(5, slot.startTime().format(TIME_FMT));
            ps.setString(6, slot.endTime().format(TIME_FMT));
            ps.setInt(7, slot.active() ? 1 : 0);
            ps.setLong(8, slot.id());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean deactivate(long scheduleId) throws SQLException {
        String sql = "UPDATE schedules SET is_active = 0 WHERE id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, scheduleId);
            return ps.executeUpdate() > 0;
        }
    }

    private ScheduleEntry mapEntry(ResultSet rs) throws SQLException {
        return new ScheduleEntry(
                mapSlot(rs),
                rs.getString("group_name"),
                rs.getString("subject_name"),
                rs.getString("teacher_name"),
                rs.getString("room_name")
        );
    }

    private ScheduleSlot mapSlot(ResultSet rs) throws SQLException {
        return new ScheduleSlot(
                rs.getLong("id"),
                rs.getLong("branch_id"),
                rs.getLong("group_id"),
                rs.getLong("teacher_id"),
                rs.getLong("room_id"),
                rs.getInt("day_of_week"),
                LocalTime.parse(rs.getString("start_time")),
                LocalTime.parse(rs.getString("end_time")),
                rs.getInt("is_active") == 1
        );
    }
}
