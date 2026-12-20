package az.edudesk.util;

import az.edudesk.model.Exam;
import az.edudesk.model.ExamScoreRow;
import az.edudesk.model.ExamSummary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExamCsvCodecTest {

    @Test
    void roundTripsFullGradingSheetWithAzerbaijaniTextAndQuotedRemarks(@TempDir Path tempDir) throws Exception {
        Exam exam = new Exam(1L, 1L, 1L, "Java OOP Sınaq", "2026-12-20", 100.0);
        ExamSummary summary = new ExamSummary(exam, "JAVA-2026-A", "Java Backend", 2, 2, 88.75, 92.0);
        List<ExamScoreRow> rows = List.of(
                new ExamScoreRow(1L, "Murad Həsənov", "ED-STU-00001001", "+994505003344", 92.0, 100.0, "Əla, \"OOP\" tam mənimsənilib"),
                new ExamScoreRow(2L, "Ləman İsmayılova", "ED-STU-00001002", "+994557008899", 85.5, 100.0, "Yaxşı nəticə")
        );

        Path csvFile = tempDir.resolve("java-exam.csv");
        ExamCsvCodec.exportToFile(summary, rows, csvFile);

        ExamCsvCodec.CsvParseResult parsed = ExamCsvCodec.parseFromFile(csvFile, 100.0);
        assertTrue(parsed.errors().isEmpty());
        assertEquals(2, parsed.validRows().size());

        assertEquals(1L, parsed.validRows().get(0).studentId());
        assertEquals("ED-STU-00001001", parsed.validRows().get(0).qrToken());
        assertEquals(92.0, parsed.validRows().get(0).score());
        assertEquals("Əla, \"OOP\" tam mənimsənilib", parsed.validRows().get(0).remarks());
        assertEquals(85.5, parsed.validRows().get(1).score());
    }

    @Test
    void parsesCompactTeacherCsvAndReportsOutOfRangeErrors() {
        String csv = """
                QR Token,Score,Remarks
                ED-STU-00001001,94.5,Top result
                ED-STU-00001002,120.0,Too high
                ED-STU-00001003,abc,Bad number
                """;
        ExamCsvCodec.CsvParseResult result = ExamCsvCodec.parseImportCsv(csv, 100.0);
        assertEquals(1, result.validRows().size());
        assertEquals("ED-STU-00001001", result.validRows().get(0).qrToken());
        assertEquals(94.5, result.validRows().get(0).score());
        assertEquals(2, result.errors().size());
    }
}
