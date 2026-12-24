package az.edudesk.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Properties;

/**
 * Centralized brand and application configuration.
 * All user-facing branding (name, tagline, currency, colors, contact) lives here
 * so the application can be rebranded from a single Java file or an external {@code brand.properties} file.
 */
public final class BrandConfig {

    public static final String BRAND_FILE_PROPERTY = "edudesk.brand.file";

    private static volatile BrandConfig current = defaultConfig();

    private final String appName;
    private final String tagline;
    private final String version;
    private final String currencyCode;
    private final String currencySymbol;
    private final String primaryColorHex;
    private final String accentColorHex;
    private final String supportEmail;
    private final String supportPhone;

    public BrandConfig(
            String appName,
            String tagline,
            String version,
            String currencyCode,
            String currencySymbol,
            String primaryColorHex,
            String accentColorHex,
            String supportEmail,
            String supportPhone
    ) {
        this.appName = requireNonBlank(appName, "appName");
        this.tagline = requireNonBlank(tagline, "tagline");
        this.version = requireNonBlank(version, "version");
        this.currencyCode = requireNonBlank(currencyCode, "currencyCode");
        this.currencySymbol = requireNonBlank(currencySymbol, "currencySymbol");
        this.primaryColorHex = requireNonBlank(primaryColorHex, "primaryColorHex");
        this.accentColorHex = requireNonBlank(accentColorHex, "accentColorHex");
        this.supportEmail = Objects.requireNonNullElse(supportEmail, "");
        this.supportPhone = Objects.requireNonNullElse(supportPhone, "");
    }

    public static BrandConfig defaultConfig() {
        return new BrandConfig(
                "EduDesk CRM",
                "Tədris Mərkəzi, Kurs və Bağça İdarəetmə Sistemi",
                "1.0.0",
                "AZN",
                "₼",
                "#2563EB",
                "#0EA5E9",
                "support@edudesk.local",
                "+994 50 000 00 00"
        );
    }

    public static BrandConfig get() {
        return current;
    }

    public static void override(BrandConfig customConfig) {
        current = Objects.requireNonNull(customConfig, "customConfig must not be null");
    }

    public static void reset() {
        current = defaultConfig();
    }

    /**
     * Builds a {@link BrandConfig} from a {@link Properties} map, falling back to {@code fallback}
     * for any missing or blank key.
     */
    public static BrandConfig fromProperties(Properties props, BrandConfig fallback) {
        Objects.requireNonNull(props, "props must not be null");
        BrandConfig base = fallback == null ? defaultConfig() : fallback;
        return new BrandConfig(
                propOrDefault(props, "brand.appName", base.getAppName()),
                propOrDefault(props, "brand.tagline", base.getTagline()),
                propOrDefault(props, "brand.version", base.getVersion()),
                propOrDefault(props, "brand.currencyCode", base.getCurrencyCode()),
                propOrDefault(props, "brand.currencySymbol", base.getCurrencySymbol()),
                propOrDefault(props, "brand.primaryColorHex", base.getPrimaryColorHex()),
                propOrDefault(props, "brand.accentColorHex", base.getAccentColorHex()),
                props.containsKey("brand.supportEmail") ? props.getProperty("brand.supportEmail", "").trim() : base.getSupportEmail(),
                props.containsKey("brand.supportPhone") ? props.getProperty("brand.supportPhone", "").trim() : base.getSupportPhone()
        );
    }

    /**
     * Loads a {@link BrandConfig} from a UTF-8 {@code .properties} file on disk and activates it.
     */
    public static BrandConfig loadFromFile(Path propertiesPath) throws IOException {
        Objects.requireNonNull(propertiesPath, "propertiesPath must not be null");
        Properties props = new Properties();
        try (InputStream is = Files.newInputStream(propertiesPath);
             InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        BrandConfig loaded = fromProperties(props, defaultConfig());
        override(loaded);
        return loaded;
    }

    /**
     * Checks {@code -Dedudesk.brand.file}, {@code ./brand.properties}, and classpath {@code /brand.properties}
     * in order. Applies the first readable file found; otherwise keeps defaults.
     *
     * @return true if an external override was loaded
     */
    public static boolean loadExternalOverridesIfPresent() {
        String customPath = System.getProperty(BRAND_FILE_PROPERTY);
        if (customPath != null && !customPath.isBlank()) {
            Path p = Path.of(customPath.trim());
            if (Files.isRegularFile(p)) {
                try {
                    loadFromFile(p);
                    return true;
                } catch (IOException ignored) {
                }
            }
        }
        Path workingDirFile = Path.of("brand.properties");
        if (Files.isRegularFile(workingDirFile)) {
            try {
                loadFromFile(workingDirFile);
                return true;
            } catch (IOException ignored) {
            }
        }
        try (InputStream cp = BrandConfig.class.getResourceAsStream("/brand.properties")) {
            if (cp != null) {
                Properties props = new Properties();
                try (InputStreamReader reader = new InputStreamReader(cp, StandardCharsets.UTF_8)) {
                    props.load(reader);
                }
                override(fromProperties(props, defaultConfig()));
                return true;
            }
        } catch (IOException ignored) {
        }
        return false;
    }

    public String getAppName() {
        return appName;
    }

    public String getTagline() {
        return tagline;
    }

    public String getVersion() {
        return version;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public String getCurrencySymbol() {
        return currencySymbol;
    }

    public String getPrimaryColorHex() {
        return primaryColorHex;
    }

    public String getAccentColorHex() {
        return accentColorHex;
    }

    public String getSupportEmail() {
        return supportEmail;
    }

    public String getSupportPhone() {
        return supportPhone;
    }

    public String formatMoney(double amount) {
        return String.format("%.2f %s", amount, currencyCode);
    }

    private static String propOrDefault(Properties props, String key, String defaultValue) {
        String val = props.getProperty(key);
        return (val == null || val.isBlank()) ? defaultValue : val.trim();
    }

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }
}
