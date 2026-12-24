package az.edudesk.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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
    void loadsPartialExternalBrandPropertiesWithSafeFallbacks(@TempDir Path tempDir) throws Exception {
        Path propsFile = tempDir.resolve("brand.properties");
        Files.writeString(propsFile, """
                brand.appName=Zəfər Tədris Mərkəzi
                brand.primaryColorHex=#0F766E
                brand.supportEmail=info@zeferkurs.az
                """, StandardCharsets.UTF_8);

        BrandConfig loaded = BrandConfig.loadFromFile(propsFile);
        assertEquals("Zəfər Tədris Mərkəzi", loaded.getAppName());
        assertEquals("#0F766E", loaded.getPrimaryColorHex());
        assertEquals("info@zeferkurs.az", loaded.getSupportEmail());
        assertEquals("AZN", loaded.getCurrencyCode(), "Unset keys should fall back to defaults");
    }

    @Test
    void rejectsBlankAppName() {
        assertThrows(IllegalArgumentException.class, () -> new BrandConfig(
                "   ", "Tagline", "1.0", "AZN", "₼", "#000000", "#FFFFFF", "", ""
        ));
    }
}
