package az.edudesk.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {

    @Test
    void hashesWithUniqueSaltsAndVerifiesCorrectly() {
        String hash1 = PasswordHasher.hash("EduDesk2026!");
        String hash2 = PasswordHasher.hash("EduDesk2026!");

        assertNotEquals(hash1, hash2, "Each hash must use a fresh random salt");
        assertTrue(PasswordHasher.verify("EduDesk2026!", hash1));
        assertTrue(PasswordHasher.verify("EduDesk2026!", hash2));
        assertFalse(PasswordHasher.verify("WrongPassword", hash1));
    }

    @Test
    void rejectsShortPasswordsAndMalformedHashes() {
        assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash("12345"));
        assertFalse(PasswordHasher.verify("admin123", "malformed-hash"));
        assertFalse(PasswordHasher.verify("admin123", null));
    }
}
