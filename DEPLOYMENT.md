# Quraşdırma və Dağıtım Bələdçisi (Deployment Guide)

## Tələblər
- **Java Development Kit:** JDK 21 (LTS) — Temurin / Oracle / GraalVM
- **Build Aləti:** Apache Maven 3.9+
- **Əməliyyat Sistemləri:** Windows 10/11, macOS (Apple Silicon & Intel), Linux (Ubuntu 22.04/24.04)

## 1. Lokal İşə Salma

```bash
# Tam JUnit 5 test paketini yoxlamaq
mvn test

# Masaüstü JavaFX tətbiqini işə salmaq
mvn javafx:run
```

Və ya hazır skriptlə (Linux / macOS):
```bash
./scripts/run-desktop.sh
```

Xüsusi brend faylı ilə işə salmaq üçün:
```bash
mvn javafx:run -Djavafx.args="-Dedudesk.brand.file=/path/to/brand.properties"
```

## 2. Demo Giriş Hesabları (İlk İşəsalmada Avtomatik Yaradılır)

| Rol | E-poçt | Şifrə | Giriş Sahəsi |
|---|---|---|---|
| **ADMIN** | `admin@edudesk.az` | `admin123` | Bütün modullar, Çoxfiliallı keçid, Analitika, Audit & Ayarlar |
| **TEACHER** | `aynur.aliyeva@edudesk.az` | `teacher123` | Müəllim Kabineti, Davamiyyət, Sınaqlar, Bağça Gündəliyi, Mesajlar |
| **PARENT** | `reshad.hasanov@mail.az` | `parent123` | Valideyn Portalı (Təqvim, İmtahanlar, Ödənişlər, Mesajlar) |

## 3. Verilənlər Bazası və Yedəkləmə (SQLite Backup)

Tətbiq ilk işəsalmada SQLite verilənlər bazasını avtomatik yaradır və bütün sxem miqrasiyalarını (`V1`–`V5`) icra edir:
- **Standart DB yolu:** `~/.edudesk/edudesk.db` (Windows: `%USERPROFILE%\.edudesk\edudesk.db`)
- **Yedəkləmə:** Tətbiqi bağlayın və `edudesk.db` faylını təhlükəsiz qovluğa/buluda kopyalayın.
- **Sıfırlama:** `edudesk.db` faylını silib tətbiqi yenidən açdıqda təmiz demo baza bərpa olunur.

## 4. JAR Paketləmə və Native Installer (`jpackage`)

```bash
# JAR paketini yığmaq
mvn clean package
```

JDK 21 daxilində gələn `jpackage` ilə Windows `.msi`/`.exe`, macOS `.dmg` və ya Linux `.deb` quraşdırıcısı hazırlamaq mümkündür:

```bash
# Nümunə (Linux / macOS / Windows üzərində müvafiq --type ilə)
jpackage \
  --name "EduDesk CRM" \
  --app-version 1.0.0 \
  --input target \
  --main-jar edudesk-crm-1.0.0.jar \
  --main-class az.edudesk.EduDeskApp \
  --vendor "EduDesk" \
  --description "Education Centre, Course & Kindergarten Management System"
```
