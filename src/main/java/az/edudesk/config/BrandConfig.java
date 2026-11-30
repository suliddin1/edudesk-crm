package az.edudesk.config;

import java.util.Objects;

/**
 * Centralized brand and application configuration.
 * All user-facing branding (name, tagline, currency, colors, contact) lives here
 * so the application can be rebranded from a single place.
 */
public final class BrandConfig {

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
                "0.1.0",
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

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }
}
