package az.edudesk.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;

/**
 * Lightweight UTF-8 localization manager supporting Azerbaijani (AZ) and English (EN).
 */
public final class I18n {

    public enum Language {
        AZ("az", "Azərbaycan"),
        EN("en", "English");

        private final String code;
        private final String displayName;

        Language(String code, String displayName) {
            this.code = code;
            this.displayName = displayName;
        }

        public String getCode() {
            return code;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    private static final Map<Language, Properties> BUNDLES = new EnumMap<>(Language.class);
    private static volatile Language currentLanguage = Language.AZ;

    static {
        for (Language lang : Language.values()) {
            BUNDLES.put(lang, loadBundle(lang));
        }
    }

    private I18n() {
    }

    public static Language getLanguage() {
        return currentLanguage;
    }

    public static void setLanguage(Language language) {
        if (language != null) {
            currentLanguage = language;
        }
    }

    public static String t(String key, Object... args) {
        Properties bundle = BUNDLES.getOrDefault(currentLanguage, BUNDLES.get(Language.AZ));
        String pattern = bundle != null ? bundle.getProperty(key) : null;
        if (pattern == null) {
            Properties fallback = BUNDLES.get(Language.AZ);
            pattern = fallback != null ? fallback.getProperty(key, key) : key;
        }
        if (args == null || args.length == 0) {
            return pattern;
        }
        return MessageFormat.format(pattern, args);
    }

    private static Properties loadBundle(Language language) {
        Properties props = new Properties();
        String path = "/i18n/messages_" + language.getCode() + ".properties";
        try (InputStream stream = I18n.class.getResourceAsStream(path)) {
            if (stream != null) {
                try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    props.load(reader);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load i18n bundle: " + path, e);
        }
        return props;
    }
}
