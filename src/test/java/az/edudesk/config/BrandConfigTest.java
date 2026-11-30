package az.edudesk.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BrandConfigTest {

    @AfterEach
    void tearDown() {
        BrandConfig.reset();
    }

    @Test
    void defaultConfigUsesAznCurrency() {
        BrandConfig cfg = BrandConfig.get();
        assertEquals("EduDesk CRM", cfg.getAppName());
        assertEquals("AZN", cfg.getCurrencyCode());
        assertEquals("150.00 AZN", cfg.formatMoney(150.0));
    }

    @Test
    void overrideRebrandsApplicationAtRuntime() {
        BrandConfig custom = new BrandConfig(
                "MyAcademy ERP",
                "Custom Education Platform",
                "1.0.0",
                "AZN",
                "₼",
                "#111827",
                "#10B981",
                "info@myacademy.az",
                "+994 55 123 45 67"
        );
        BrandConfig.override(custom);
        assertEquals("MyAcademy ERP", BrandConfig.get().getAppName());
        assertEquals("info@myacademy.az", BrandConfig.get().getSupportEmail());
    }

    @Test
    void rejectsBlankAppName() {
        assertThrows(IllegalArgumentException.class, () -> new BrandConfig(
                "   ", "Tagline", "1.0", "AZN", "₼", "#000000", "#FFFFFF", "", ""
        ));
    }
}
