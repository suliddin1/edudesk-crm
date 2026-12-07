package az.edudesk.model;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperationalModelsTest {

    @Test
    void scheduleSlotDetectsTimeOverlapsOnSameDay() {
        ScheduleSlot morning = new ScheduleSlot(
                1L, 1L, 1L, 1L, 1L, 1, LocalTime.of(10, 0), LocalTime.of(11, 30), true
        );
        ScheduleSlot overlapping = new ScheduleSlot(
                2L, 1L, 2L, 1L, 2L, 1, LocalTime.of(11, 0), LocalTime.of(12, 30), true
        );
        ScheduleSlot backToBack = new ScheduleSlot(
                3L, 1L, 3L, 1L, 1L, 1, LocalTime.of(11, 30), LocalTime.of(13, 0), true
        );
        ScheduleSlot otherDay = new ScheduleSlot(
                4L, 1L, 4L, 1L, 1L, 2, LocalTime.of(10, 0), LocalTime.of(11, 30), true
        );

        assertTrue(morning.overlapsWith(overlapping));
        assertFalse(morning.overlapsWith(backToBack));
        assertFalse(morning.overlapsWith(otherDay));
    }

    @Test
    void examResultCalculatesPercentageAndRejectsOutOfBoundsScore() {
        ExamResult result = new ExamResult(1L, 1L, 1L, 87.5, 100.0, "Əla nəticə");
        assertEquals(87.5, result.percentage());

        assertThrows(IllegalArgumentException.class, () -> new ExamResult(2L, 1L, 1L, 105.0, 100.0, ""));
    }

    @Test
    void paymentRejectsNonPositiveAmount() {
        assertThrows(IllegalArgumentException.class, () -> new Payment(
                1L, 1L, 1L, 1L, 0.0, PaymentMethod.CASH, "2026-12", "RCP-001", ""
        ));
    }

    @Test
    void directMessagePreventsSelfMessaging() {
        assertThrows(IllegalArgumentException.class, () -> new DirectMessage(
                1L, 1L, 5L, 5L, "Salam", false
        ));
    }
}
