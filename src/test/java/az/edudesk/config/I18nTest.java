package az.edudesk.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class I18nTest {

    @AfterEach
    void tearDown() {
        I18n.setLanguage(I18n.Language.AZ);
    }

    @Test
    void loadsAzerbaijaniAndEnglishKeys() {
        I18n.setLanguage(I18n.Language.AZ);
        assertEquals("Tələbələr", I18n.t("nav.students"));

        I18n.setLanguage(I18n.Language.EN);
        assertEquals("Students", I18n.t("nav.students"));
    }

    @Test
    void formatsParameterizedMessages() {
        I18n.setLanguage(I18n.Language.AZ);
        assertTrue(I18n.t("dashboard.welcome", "Admin").contains("Admin"));
    }

    @Test
    void returnsKeyWhenMissing() {
        assertEquals("missing.key.example", I18n.t("missing.key.example"));
    }
}
