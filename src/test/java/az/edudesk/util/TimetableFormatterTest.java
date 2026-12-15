package az.edudesk.util;

import az.edudesk.config.I18n;
import az.edudesk.model.ScheduleEntry;
import az.edudesk.model.ScheduleSlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimetableFormatterTest {

    @AfterEach
    void resetLanguage() {
        I18n.setLanguage(I18n.Language.AZ);
    }

    @Test
    void formatsLocalizedDayNamesInAzAndEn() {
        I18n.setLanguage(I18n.Language.AZ);
        assertEquals("Bazar ertəsi", TimetableFormatter.dayName(1));
        assertEquals("Bazar", TimetableFormatter.dayName(7));

        I18n.setLanguage(I18n.Language.EN);
        assertEquals("Monday", TimetableFormatter.dayName(1));
        assertEquals("Sunday", TimetableFormatter.dayName(7));

        assertThrows(IllegalArgumentException.class, () -> TimetableFormatter.dayName(0));
    }

    @Test
    void parsesStrictHhMmAndRejectsMalformedTime() {
        assertEquals(LocalTime.of(9, 30), TimetableFormatter.parseTimeStrict("09:30"));
        assertEquals(LocalTime.of(18, 45), TimetableFormatter.parseTimeStrict(" 18:45 "));
        assertThrows(IllegalArgumentException.class, () -> TimetableFormatter.parseTimeStrict("9:30"));
        assertThrows(IllegalArgumentException.class, () -> TimetableFormatter.parseTimeStrict("25:00"));
        assertThrows(IllegalArgumentException.class, () -> TimetableFormatter.parseTimeStrict(""));
    }

    @Test
    void groupsEntriesByWeekdaySortedByStartTimeAndComputesTotalHours() {
        ScheduleEntry monLate = new ScheduleEntry(
                new ScheduleSlot(1L, 1L, 1L, 1L, 1L, 1, LocalTime.of(18, 30), LocalTime.of(20, 30), true),
                "JAVA-2026-A", "Java", "Aynur", "Otaq 101"
        );
        ScheduleEntry monEarly = new ScheduleEntry(
                new ScheduleSlot(2L, 1L, 2L, 2L, 2L, 1, LocalTime.of(10, 0), LocalTime.of(11, 30), true),
                "IELTS-01", "IELTS", "Elvin", "Otaq 202"
        );
        ScheduleEntry wed = new ScheduleEntry(
                new ScheduleSlot(3L, 1L, 1L, 1L, 1L, 3, LocalTime.of(18, 30), LocalTime.of(20, 30), true),
                "JAVA-2026-A", "Java", "Aynur", "Otaq 101"
        );

        Map<Integer, List<ScheduleEntry>> grouped = TimetableFormatter.groupByDayOfWeek(List.of(monLate, monEarly, wed));
        assertEquals(7, grouped.size());
        assertEquals(2, grouped.get(1).size());
        assertEquals("IELTS-01", grouped.get(1).get(0).groupName());
        assertEquals("JAVA-2026-A", grouped.get(1).get(1).groupName());
        assertEquals(1, grouped.get(3).size());
        assertTrue(grouped.get(7).isEmpty());

        assertEquals(5.5, TimetableFormatter.totalWeeklyHours(List.of(monLate, monEarly, wed)));
    }
}
