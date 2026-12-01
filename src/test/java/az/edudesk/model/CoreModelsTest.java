package az.edudesk.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreModelsTest {

    @Test
    void studentAutoGeneratesQrTokenAndCalculatesDiscount() {
        Student student = new Student(
                1L, 1L, null, "Murad Əliyev", "2010-05-12", "+994501234567",
                "Rəşad Əliyev", "+994507654321", "", StudentStatus.ACTIVE, 15.0, ""
        );

        assertTrue(student.qrToken().startsWith("ED-STU-"));
        assertEquals(170.0, student.applyDiscount(200.0));
    }

    @Test
    void studentRejectsOutOfRangeDiscount() {
        assertThrows(IllegalArgumentException.class, () -> new Student(
                1L, 1L, null, "Leyla Həsənova", null, null,
                "Nigar Həsənova", "+994552223344", "ED-STU-12345678",
                StudentStatus.ACTIVE, 120.0, null
        ));
    }

    @Test
    void roomAndGroupValidatePositiveCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new Room(1L, 1L, "Otaq 101", 0, "1", true));
        assertThrows(IllegalArgumentException.class, () -> new StudyGroup(
                1L, 1L, "Java Backend #1", 1L, 1L, 1L, 0, 250.0, "2026-12-01", true
        ));
    }

    @Test
    void userValidatesEmailAndRole() {
        assertThrows(IllegalArgumentException.class, () -> new User(
                1L, 1L, "Admin", "invalid-email", null, "hash", Role.ADMIN, true
        ));
    }
}
