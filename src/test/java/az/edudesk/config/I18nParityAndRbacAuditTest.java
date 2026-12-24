package az.edudesk.config;

import az.edudesk.model.Role;
import az.edudesk.security.RoleAccessPolicy;
import az.edudesk.ui.NavItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Automated quality gate ensuring 100% AZ/EN i18n resource key parity, non-blank translations,
 * NavItem localization coverage, and complete RBAC role policy sanity.
 */
class I18nParityAndRbacAuditTest {

    @AfterEach
    void tearDown() {
        I18n.setLanguage(I18n.Language.AZ);
    }

    @Test
    void azerbaijaniAndEnglishBundlesHaveExactKeyParityAndNonBlankValues() throws Exception {
        Properties az = loadProps("/i18n/messages_az.properties");
        Properties en = loadProps("/i18n/messages_en.properties");

        Set<String> azKeys = new TreeSet<>(az.stringPropertyNames());
        Set<String> enKeys = new TreeSet<>(en.stringPropertyNames());

        Set<String> missingInEn = new TreeSet<>(azKeys);
        missingInEn.removeAll(enKeys);
        Set<String> missingInAz = new TreeSet<>(enKeys);
        missingInAz.removeAll(azKeys);

        assertEquals(Set.of(), missingInEn, "Keys present in messages_az.properties but missing in messages_en.properties");
        assertEquals(Set.of(), missingInAz, "Keys present in messages_en.properties but missing in messages_az.properties");
        assertTrue(azKeys.size() >= 150, "Expected comprehensive localization dictionary");

        for (String key : azKeys) {
            assertFalse(az.getProperty(key, "").isBlank(), "Blank AZ translation for key: " + key);
            assertFalse(en.getProperty(key, "").isBlank(), "Blank EN translation for key: " + key);
        }
    }

    @Test
    void allNavItemsAreLocalizedAndAllRolesHaveAccessibleModules() {
        for (NavItem item : NavItem.values()) {
            I18n.setLanguage(I18n.Language.AZ);
            assertNotEquals(item.getI18nKey(), I18n.t(item.getI18nKey()),
                    "Missing AZ label for NavItem." + item.name());

            I18n.setLanguage(I18n.Language.EN);
            assertNotEquals(item.getI18nKey(), I18n.t(item.getI18nKey()),
                    "Missing EN label for NavItem." + item.name());
        }

        for (Role role : Role.values()) {
            Set<NavItem> allowed = RoleAccessPolicy.allowedModules(role);
            assertFalse(allowed.isEmpty(), "Role must have at least one permitted module: " + role);
        }
        assertEquals(Set.of(NavItem.values()), RoleAccessPolicy.allowedModules(Role.ADMIN));
    }

    private Properties loadProps(String resourcePath) throws Exception {
        Properties props = new Properties();
        try (InputStream is = getClass().getResourceAsStream(resourcePath)) {
            assertNotNull(is, "Missing resource: " + resourcePath);
            try (InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
        }
        return props;
    }
}
