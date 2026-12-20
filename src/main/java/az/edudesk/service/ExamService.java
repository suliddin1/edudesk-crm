package az.edudesk.service;

import az.edudesk.model.Exam;
import az.edudesk.model.ExamScoreRow;
import az.edudesk.model.ExamSummary;
import az.edudesk.model.Role;
import az.edudesk.model.User;
import az.edudesk.repository.ExamRepository;
import az.edudesk.security.SessionManager;
import az.edudesk.util.ExamCsvCodec;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Branch-scoped exam & mock test service managing exam creation, inline bulk grading,
 * CSV score import/export, RBAC enforcement, and optional parent result notifications.
 */
public final class ExamService {

    public record GradeSaveResult(int savedCount, int notificationsQueued) {
    }

    public record CsvImportSummary(int importedCount, int skippedCount, int notificationsQueued, List<String> errors) {
    }

    private final ExamRepository examRepository;
    private final SessionManager sessionManager;

    public ExamService(ExamRepository examRepository, SessionManager sessionManager) {
        this.examRepository = Objects.requireNonNull(examRepository, "examRepository must not be null");
        this.sessionManager = Objects.requireNonNull(sessionManager, "sessionManager must not be null");
    }

    public boolean canManageExams() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER || u.role() == Role.TEACHER)
                .orElse(false);
    }

    public boolean canDeleteExams() {
        return sessionManager.getCurrentUser()
                .map(u -> u.role() == Role.ADMIN || u.role() == Role.MANAGER)
                .orElse(false);
    }

    public List<ExamSummary> listExams(Long groupIdFilter) throws SQLException {
        sessionManager.requireCurrentUser();
        return examRepository.findExamSummaries(sessionManager.getActiveBranchId(), groupIdFilter);
    }

    public Exam createExam(long groupId, String title, LocalDate examDate, double maxScore) throws SQLException {
        requireExamWritePermission();
        Objects.requireNonNull(examDate, "examDate must not be null");
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Exam title must not be blank");
        }
        if (maxScore <= 0.0 || Double.isNaN(maxScore) || Double.isInfinite(maxScore)) {
            throw new IllegalArgumentException("maxScore must be a positive number");
        }
        return examRepository.createExam(new Exam(
                0L, sessionManager.getActiveBranchId(), groupId, title.trim(), examDate.toString(), maxScore
        ));
    }

    public boolean deleteExam(long examId) throws SQLException {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER) {
            throw new SecurityException("Only ADMIN or MANAGER users can delete exams");
        }
        return examRepository.deleteExam(examId, sessionManager.getActiveBranchId());
    }

    public List<ExamScoreRow> loadGradingSheet(long examId) throws SQLException {
        sessionManager.requireCurrentUser();
        return examRepository.loadGradingSheet(examId);
    }

    public GradeSaveResult saveGrades(
            long examId,
            Map<Long, Double> scoresByStudent,
            Map<Long, String> remarksByStudent,
            boolean notifyParents
    ) throws SQLException {
        requireExamWritePermission();
        Exam exam = examRepository.findById(examId)
                .orElseThrow(() -> new IllegalArgumentException("Exam not found: #" + examId));
        if (exam.branchId() != sessionManager.getActiveBranchId()) {
            throw new IllegalStateException("Exam belongs to another branch");
        }
        if (scoresByStudent == null || scoresByStudent.isEmpty()) {
            throw new IllegalArgumentException("At least one student score must be provided");
        }

        Map<Long, Double> validated = new LinkedHashMap<>();
        List<Long> gradedIds = new ArrayList<>();
        for (Map.Entry<Long, Double> entry : scoresByStudent.entrySet()) {
            Long studentId = entry.getKey();
            Double score = entry.getValue();
            if (studentId == null || score == null) {
                continue;
            }
            if (Double.isNaN(score) || Double.isInfinite(score) || score < 0.0 || score > exam.maxScore()) {
                throw new IllegalArgumentException(
                        "Score " + score + " for student #" + studentId + " must be between 0 and " + exam.maxScore());
            }
            validated.put(studentId, score);
            gradedIds.add(studentId);
        }

        int saved = examRepository.upsertScoresBatch(examId, validated, remarksByStudent);
        int notifications = notifyParents
                ? examRepository.queueExamResultNotifications(exam.branchId(), examId, gradedIds)
                : 0;
        return new GradeSaveResult(saved, notifications);
    }

    public Path exportGradesToCsv(long examId, Path outputPath) throws SQLException, IOException {
        sessionManager.requireCurrentUser();
        ExamSummary summary = examRepository.findSummaryById(examId)
                .orElseThrow(() -> new IllegalArgumentException("Exam not found: #" + examId));
        List<ExamScoreRow> sheet = examRepository.loadGradingSheet(examId);
        return ExamCsvCodec.exportToFile(summary, sheet, outputPath);
    }

    public CsvImportSummary importGradesFromCsv(long examId, Path csvPath, boolean notifyParents)
            throws SQLException, IOException {
        requireExamWritePermission();
        Exam exam = examRepository.findById(examId)
                .orElseThrow(() -> new IllegalArgumentException("Exam not found: #" + examId));
        if (exam.branchId() != sessionManager.getActiveBranchId()) {
            throw new IllegalStateException("Exam belongs to another branch");
        }

        ExamCsvCodec.CsvParseResult parsed = ExamCsvCodec.parseFromFile(csvPath, exam.maxScore());
        List<String> allErrors = new ArrayList<>(parsed.errors());

        List<ExamScoreRow> enrolledSheet = examRepository.loadGradingSheet(examId);
        Map<Long, Long> byId = new HashMap<>();
        Map<String, Long> byQr = new HashMap<>();
        for (ExamScoreRow row : enrolledSheet) {
            byId.put(row.studentId(), row.studentId());
            if (row.qrToken() != null && !row.qrToken().isBlank()) {
                byQr.put(row.qrToken().trim().toUpperCase(Locale.ROOT), row.studentId());
            }
        }

        Map<Long, Double> scoresToSave = new LinkedHashMap<>();
        Map<Long, String> remarksToSave = new LinkedHashMap<>();
        int skipped = parsed.errors().size();

        for (ExamCsvCodec.ImportedScoreRow row : parsed.validRows()) {
            Long matchedStudentId = null;
            if (row.studentId() != null && byId.containsKey(row.studentId())) {
                matchedStudentId = row.studentId();
            } else if (row.qrToken() != null) {
                matchedStudentId = byQr.get(row.qrToken().trim().toUpperCase(Locale.ROOT));
            }
            if (matchedStudentId == null) {
                skipped++;
                allErrors.add("Student not enrolled in this exam's group: "
                        + (row.qrToken() != null ? row.qrToken() : "#" + row.studentId()));
                continue;
            }
            scoresToSave.put(matchedStudentId, row.score());
            if (row.remarks() != null && !row.remarks().isBlank()) {
                remarksToSave.put(matchedStudentId, row.remarks());
            }
        }

        if (scoresToSave.isEmpty()) {
            return new CsvImportSummary(0, skipped, 0, allErrors);
        }

        GradeSaveResult saved = saveGrades(examId, scoresToSave, remarksToSave, notifyParents);
        return new CsvImportSummary(saved.savedCount(), skipped, saved.notificationsQueued(), allErrors);
    }

    private void requireExamWritePermission() {
        User user = sessionManager.requireCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.MANAGER && user.role() != Role.TEACHER) {
            throw new SecurityException("Only ADMIN, MANAGER, or TEACHER users can manage exams and grades");
        }
    }
}
