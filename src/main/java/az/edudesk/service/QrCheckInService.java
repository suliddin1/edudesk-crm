package az.edudesk.service;

import az.edudesk.model.AttendanceHistoryEntry;
import az.edudesk.model.AttendanceRecord;
import az.edudesk.model.AttendanceStatus;
import az.edudesk.model.QrCheckInResult;
import az.edudesk.model.Role;
import az.edudesk.model.Student;
import az.edudesk.model.StudentAttendanceSummary;
import az.edudesk.model.StudentStatus;
import az.edudesk.model.User;
import az.edudesk.repository.AttendanceRepository;
import az.edudesk.repository.StudentRepository;
import az.edudesk.security.SessionManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * QR-badge attendance verification service and attendance reporting/CSV export engine.
 * Supports hardware barcode/QR scanners, duplicate scan protection, RBAC enforcement,
 * branch/group enrollment validation, and per-student attendance analytics.
 */
public final class QrCheckInService {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final AttendanceRepository attendanceRepository;
    private final StudentRepository studentRepository;
    private final SessionManager sessionManager;
    private final Clock clock;

    public QrCheckInService(
            AttendanceRepository attendanceRepository,
            StudentRepository studentRepository,
            SessionManager sessionManager
    ) {
        this(attendanceRepository, studentRepository, sessionManager, Clock.systemDefaultZone());
    }

    public QrCheckInService(
            AttendanceRepository attendanceRepository,
            StudentRepository studentRepository,
            SessionManager sessionManager,
            Clock clock
    ) {
        this.attendanceRepository = Objects.requireNonNull(attendanceRepository, "attendanceRepository must not be null");
        this.studentRepository = Objects.requireNonNull(studentRepository, "studentRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public boolean canCheckIn() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER || u.role() == Role.TEACHER)
                .orElse(false);
    }

    /**
     * Normalizes raw scanner payloads such as {@code ED-STU-00001001},
     * {@code EDUDESK:ED-STU-00001001}, or {@code edudesk://student/ED-STU-00001001}.
     */
    public static String parseQrToken(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            throw new IllegalArgumentException("QR token must not be empty");
        }
        String cleaned = rawPayload.trim();
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (lower.startsWith("edudesk://student/")) {
            cleaned = cleaned.substring("edudesk://student/".length());
        } else if (lower.startsWith("edudesk:")) {
            cleaned = cleaned.substring("edudesk:".length());
        }
        int queryIdx = cleaned.indexOf('?');
        if (queryIdx >= 0) {
            cleaned = cleaned.substring(0, queryIdx);
        }
        cleaned = cleaned.trim().toUpperCase(Locale.ROOT);
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("QR token must not be empty");
        }
        return cleaned;
    }

    public QrCheckInResult checkInByQr(
            long groupId,
            LocalDate lessonDate,
            String rawQrPayload,
            boolean markAsLate
    ) throws SQLException {
        User recorder = requireRecorderPermission();
        Objects.requireNonNull(lessonDate, "lessonDate must not be null");
        String token = parseQrToken(rawQrPayload);

        Student student = studentRepository.findByQrToken(token)
                .orElseThrow(() -> new IllegalArgumentException("QR token not recognized: " + token));

        long activeBranchId = sessionManager.getActiveBranchId();
        if (student.branchId() != activeBranchId) {
            throw new IllegalStateException("Student belongs to another branch and cannot check in here");
        }
        if (student.status() != StudentStatus.ACTIVE) {
            throw new IllegalStateException("Student is not ACTIVE (current status: " + student.status() + ")");
        }
        if (!attendanceRepository.isStudentEnrolledInGroup(groupId, student.id())) {
            throw new IllegalStateException("Student " + student.fullName() + " is not actively enrolled in this group");
        }

        String groupName = attendanceRepository.findGroupName(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Study group not found: #" + groupId));
        String dateIso = lessonDate.toString();
        LocalTime now = LocalTime.now(clock).withNano(0);

        Optional<AttendanceRecord> existing = attendanceRepository.findExistingAttendance(groupId, student.id(), dateIso);
        if (existing.isPresent() && (existing.get().status() == AttendanceStatus.PRESENT
                || existing.get().status() == AttendanceStatus.LATE)) {
            return new QrCheckInResult(
                    student.id(),
                    student.fullName(),
                    student.qrToken(),
                    groupId,
                    groupName,
                    dateIso,
                    existing.get().status(),
                    true,
                    now
            );
        }

        AttendanceStatus status = markAsLate ? AttendanceStatus.LATE : AttendanceStatus.PRESENT;
        String note = "QR check-in @ " + now.format(TIME_FMT);
        attendanceRepository.upsertSingle(new AttendanceRecord(
                0L,
                activeBranchId,
                groupId,
                student.id(),
                dateIso,
                status,
                true,
                recorder.id(),
                note
        ));

        return new QrCheckInResult(
                student.id(),
                student.fullName(),
                student.qrToken(),
                groupId,
                groupName,
                dateIso,
                status,
                false,
                now
        );
    }

    public List<AttendanceHistoryEntry> getHistory(
            Long groupIdFilter,
            LocalDate fromDate,
            LocalDate toDate,
            AttendanceStatus statusFilter,
            int limit
    ) throws SQLException {
        sessionManager.requireCurrentUser();
        validateDateRange(fromDate, toDate);
        return attendanceRepository.findHistory(
                sessionManager.getActiveBranchId(),
                groupIdFilter,
                fromDate != null ? fromDate.toString() : null,
                toDate != null ? toDate.toString() : null,
                statusFilter,
                limit
        );
    }

    public List<StudentAttendanceSummary> getStudentSummaries(
            Long groupIdFilter,
            LocalDate fromDate,
            LocalDate toDate
    ) throws SQLException {
        sessionManager.requireCurrentUser();
        validateDateRange(fromDate, toDate);
        return attendanceRepository.summarizeByStudent(
                sessionManager.getActiveBranchId(),
                groupIdFilter,
                fromDate != null ? fromDate.toString() : null,
                toDate != null ? toDate.toString() : null
        );
    }

    public String exportHistoryCsv(List<AttendanceHistoryEntry> entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("Date,Group,Student,QR Token,Status,Method,Notes\n");
        if (entries != null) {
            for (AttendanceHistoryEntry e : entries) {
                sb.append(csvCell(e.lessonDate())).append(',')
                        .append(csvCell(e.groupName())).append(',')
                        .append(csvCell(e.studentName())).append(',')
                        .append(csvCell(e.qrToken())).append(',')
                        .append(csvCell(e.status().name())).append(',')
                        .append(csvCell(e.methodCode())).append(',')
                        .append(csvCell(e.notes() != null ? e.notes() : ""))
                        .append('\n');
            }
        }
        return sb.toString();
    }

    public Path exportHistoryCsvToFile(List<AttendanceHistoryEntry> entries, Path outputPath) throws IOException {
        Objects.requireNonNull(outputPath, "outputPath must not be null");
        String csv = "\uFEFF" + exportHistoryCsv(entries);
        Files.writeString(outputPath, csv, StandardCharsets.UTF_8);
        return outputPath;
    }

    private void validateDateRange(LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("Start date cannot be after end date");
        }
    }

    private User requireRecorderPermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER && user.role() != Role.TEACHER) {
            throw new SecurityException("Only ADMIN, MANAGER, or TEACHER users can perform QR check-in");
        }
        return user;
    }

    private String csvCell(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r");
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
