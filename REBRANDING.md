# Rebranding Bələdçisi (1-Fayllıq Fərdiləşdirmə)

Bu layihə 30 günün sonunda öz brendinizə, kursunuza və ya bağçanıza **1–2 dəqiqə ərzində** tam uyğunlaşdırıla bilməsi üçün mərkəzləşdirilmiş arxitektura ilə qurulub.

## 1. Kod Dəyişmədən Rebranding (`brand.properties`)

1. Şablon faylı layihənin kök qovluğuna köçürün:
   ```bash
   cp src/main/resources/brand.properties.example brand.properties
   ```
2. `brand.properties` faylında yalnız dəyişmək istədiyiniz sətirləri yeniləyin:
   ```properties
   brand.appName=Zəfər Akademiya CRM
   brand.tagline=Tədris Mərkəzi və Kurs İdarəetmə Sistemi
   brand.currencyCode=AZN
   brand.currencySymbol=₼
   brand.primaryColorHex=#0F766E
   brand.accentColorHex=#14B8A6
   brand.supportEmail=info@zeferakademiya.az
   brand.supportPhone=+994 50 123 45 67
   ```
3. Tətbiqi işə salın (`mvn javafx:run`). `EduDeskApp` avtomatik olaraq `./brand.properties` faylını (və ya `-Dedudesk.brand.file=/yol/brand.properties` parametrini) oxuyur və aşağıdakı bütün yerləri avtomatik yeniləyir:
   - Pəncərə başlığı və sol menyu brend adı
   - Çap olunan HTML/Mətn ödəniş qəbzləri (`ReceiptFormatter`)
   - İcraedici analitika PDF/HTML hesabatları (`ExecutiveReportExporter`)
   - Bağça gündəlik hesabat WhatsApp mətnləri (`KindergartenReportService`)

## 2. Sabit (Default) Brendi Kodda Dəyişmək

Default dəyərləri daimi dəyişmək üçün yalnız bir metodu redaktə edin:
- `src/main/java/az/edudesk/config/BrandConfig.java` → `defaultConfig()`

## 3. UI Rəng Palitrasını Dəyişmək (`theme.css`)

Bütün JavaFX rəng dəyişənləri bir CSS blokunda toplanıb (`src/main/resources/css/theme.css`, sətir 1–13):

```css
.root {
    -ed-primary: #2563EB;        /* Əsas düymə və aktiv menyu rəngi */
    -ed-primary-dark: #1D4ED8;   /* Hover rəngi */
    -ed-sidebar-bg: #0F172A;     /* Sol menyu fonu */
    -ed-sidebar-hover: #1E293B;  /* Sol menyu hover fonu */
}
```

## 4. Mətn və Terminologiyanı Dəyişmək (AZ / EN)

- Azərbaycan dili: `src/main/resources/i18n/messages_az.properties`
- İngilis dili: `src/main/resources/i18n/messages_en.properties`

> **Qeyd:** `I18nParityAndRbacAuditTest` testi hər iki dil faylında açarların 100% bərabərliyini avtomatik yoxlayır. Yeni açar əlavə edərkən hər iki fayla yazın.

## 5. Başlanğıc Demo Məlumatlarını Dəyişmək

İlk işəsalmada yüklənən filialları, fənləri və demo hesabları öz mərkəzinizə uyğunlaşdırmaq üçün:
- `src/main/java/az/edudesk/db/DatabaseSeeder.java` faylını redaktə edin və lokal SQLite bazasını (`~/.edudesk/edudesk.db`) yenidən yaradın.
