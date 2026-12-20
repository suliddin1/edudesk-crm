package az.edudesk.util;

import az.edudesk.model.ExamScoreRow;
import az.edudesk.model.ExamSummary;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Zero-dependency RFC 4180 CSV encoder and parser for exam grading sheets.
 * Supports UTF-8 BOM for Azerbaijani characters in Excel and accepts both full exported sheets
 * and compact 3-column teacher score CSVs ({@code QR Token,Score,Remarks}).
 */
public final class ExamCsvCodec {

    public record ImportedScoreRow(Long studentId, String qrToken, double score, String remarks) {
    }

    public record CsvParseResult(List<ImportedScoreRow> validRows, List<String> errors) {
    }

    private ExamCsvCodec() {
    }

    public static String exportGradingSheetCsv(ExamSummary summary, List<ExamScoreRow> rows) {
        Objects.requireNonNull(summary, "summary must not be null");
        StringBuilder sb = new StringBuilder();
        sb.append("Student ID,QR Token,Student Name,Score,Max Score,Percentage,Grade,Remarks\n");
        if (rows != null) {
            for (ExamScoreRow row : rows) {
                sb.append(row.studentId()).append(',')
                        .append(csvCell(row.qrToken())).append(',')
                        .append(csvCell(row.studentName())).append(',')
                        .append(row.score() != null ? formatScore(row.score()) : "").append(',')
                        .append(formatScore(row.maxScore())).append(',')
                        .append(row.percentage() != null ? String.format(Locale.US, "%.1f%%", row.percentage()) : "").append(',')
                        .append(row.letterGrade()).append(',')
                        .append(csvCell(row.remarks() != null ? row.remarks() : ""))
                        .append('\n');
            }
        }
        return sb.toString();
    }

    public static Path exportToFile(ExamSummary summary, List<ExamScoreRow> rows, Path outputPath) throws IOException {
        Objects.requireNonNull(outputPath, "outputPath must not be null");
        Files.writeString(outputPath, "\uFEFF" + exportGradingSheetCsv(summary, rows), StandardCharsets.UTF_8);
        return outputPath;
    }

    public static CsvParseResult parseFromFile(Path inputPath, double maxScore) throws IOException {
        Objects.requireNonNull(inputPath, "inputPath must not be null");
        String content = Files.readString(inputPath, StandardCharsets.UTF_8);
        return parseImportCsv(content, maxScore);
    }

    public static CsvParseResult parseImportCsv(String csvContent, double maxScore) {
        if (maxScore <= 0.0) {
            throw new IllegalArgumentException("maxScore must be positive");
        }
        List<ImportedScoreRow> valid = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        if (csvContent == null || csvContent.isBlank()) {
            return new CsvParseResult(valid, List.of("CSV content is empty"));
        }

        String normalized = csvContent.startsWith("\uFEFF") ? csvContent.substring(1) : csvContent;
        String[] lines = normalized.split("\\R");
        boolean compactMode = false;
        boolean headerChecked = false;

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            List<String> cols = splitCsvLine(line);
            int lineNo = i + 1;

            if (!headerChecked) {
                headerChecked = true;
                String firstLower = cols.get(0).trim().toLowerCase(Locale.ROOT);
                if (firstLower.contains("student") || firstLower.contains("qr")) {
                    compactMode = cols.size() <= 3;
                    continue;
                }
                compactMode = cols.size() <= 3;
            }

            try {
                if (compactMode) {
                    parseCompactRow(cols, lineNo, maxScore, valid, errors);
                } else {
                    parseFullRow(cols, lineNo, maxScore, valid, errors);
                }
            } catch (Exception ex) {
                errors.add("Line " + lineNo + ": " + ex.getMessage());
            }
        }
        return new CsvParseResult(valid, errors);
    }

    private static void parseFullRow(
            List<String> cols,
            int lineNo,
            double maxScore,
            List<ImportedScoreRow> valid,
            List<String> errors
    ) {
        if (cols.size() < 4) {
            errors.add("Line " + lineNo + ": expected at least 4 columns (Student ID, QR Token, Name, Score)");
            return;
        }
        String rawId = cols.get(0).trim();
        String qrToken = cols.get(1).trim();
        String rawScore = cols.get(3).trim();
        String remarks = cols.size() >= 8 ? cols.get(7).trim() : (cols.size() >= 5 ? cols.get(cols.size() - 1).trim() : "");

        if (rawScore.isEmpty()) {
            // Blank score cell means ungraded; skip quietly
            return;
        }
        Long studentId = parseOptionalLong(rawId);
        if (studentId == null && qrToken.isEmpty()) {
            errors.add("Line " + lineNo + ": missing both Student ID and QR Token");
            return;
        }
        double score = parseScore(rawScore, maxScore, lineNo);
        valid.add(new ImportedScoreRow(studentId, qrToken.isEmpty() ? null : qrToken, score, remarks));
    }

    private static void parseCompactRow(
            List<String> cols,
            int lineNo,
            double maxScore,
            List<ImportedScoreRow> valid,
            List<String> errors
    ) {
        if (cols.size() < 2) {
            errors.add("Line " + lineNo + ": expected Identifier,Score[,Remarks]");
            return;
        }
        String identifier = cols.get(0).trim();
        String rawScore = cols.get(1).trim();
        String remarks = cols.size() >= 3 ? cols.get(2).trim() : "";

        if (rawScore.isEmpty()) {
            return;
        }
        Long studentId = parseOptionalLong(identifier);
        String qrToken = studentId == null ? identifier : null;
        if (studentId == null && (qrToken == null || qrToken.isEmpty())) {
            errors.add("Line " + lineNo + ": empty student identifier");
            return;
        }
        double score = parseScore(rawScore, maxScore, lineNo);
        valid.add(new ImportedScoreRow(studentId, qrToken, score, remarks));
    }

    private static double parseScore(String rawScore, double maxScore, int lineNo) {
        double score;
        try {
            score = Double.parseDouble(rawScore.replace(',', '.'));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("invalid numeric score '" + rawScore + "'");
        }
        if (score < 0.0 || score > maxScore) {
            throw new IllegalArgumentException("score " + score + " out of range 0.." + maxScore + " (line " + lineNo + ")");
        }
        return Math.round(score * 100.0) / 100.0;
    }

    private static Long parseOptionalLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            long id = Long.parseLong(value.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static List<String> splitCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString());
        return fields;
    }

    private static String formatScore(double score) {
        return String.format(Locale.US, "%.2f", score);
    }

    private static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
