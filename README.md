# EduDesk CRM (`v1.0.0`)

[![EduDesk CRM CI](https://github.com/suliddin1/edudesk-crm/actions/workflows/ci.yml/badge.svg)](https://github.com/suliddin1/edudesk-crm/actions/workflows/ci.yml)

Tədris mərkəzləri, kurslar və uşaq bağçaları üçün **Java 21 + JavaFX 21 + SQLite** əsaslı tam funksional masaüstü (desktop) ERP / CRM və Valideyn/Müəllim Portalı platforması.

## Tamamlanmış Modullar (14 Modul)

| Modul | Əsas İmkanlar |
|---|---|
| **İdarə Paneli (Dashboard)** | Real-vaxt SQLite KPI kartları, aylıq gəlir və davamiyyət qrafikləri, bugünkü dərslər, son bildirişlər |
| **Tələbə Bazası & QR ID** | Axtarış/filtr, valideyn məlumatları, ailə endirimi, sıfır-asılılıqlı PNG **QR ID kart** generasiyası |
| **Müəllim Bazası** | Müəllim profilləri, ixtisaslaşma, **Sabit / Saatlıq / Faiz** əmək haqqı modelləri |
| **Qruplar, Fənlər & Otaqlar** | Fənn tarifləri (`AZN`), otaq tutumu yoxlaması, qrupa tələbə əlavə/çıxarma |
| **Dərs Cədvəli** | Həftəlik/günlük təqvim, müəllim/otaq/qrup kəsişməsinin avtomatik qarşısının alınması |
| **Manual & QR Davamiyyət** | Elektron jurnal (`PRESENT`/`LATE`/`ABSENT`/`EXCUSED`), QR Kiosk skan, dublikat qoruması, CSV eksport |
| **Maliyyə, Borclar & Maaş (AZN)** | Ödəniş planları, ardıcıl HTML/mətn qəbzlər (`ED-RCP-YYYYMM-NNN`), gecikən borc xatırlatması, əmək haqqı & kassa hesabatı |
| **Sınaq & İmtahanlar** | ECTS (`A`–`F`) qiymətləndirmə, RFC 4180 CSV idxal/eksport, inkişaf qrafikləri, risk altında olan tələbələr & liderlər lövhəsi |
| **CRM & Satış Qıfı** | 5 sütunlu drag-and-drop Kanban lövhəsi, zəng/görüş jurnalı, mənbə analitikası, 1-klik **Lead → Tələbə** çevirmə |
| **SMS & WhatsApp Mərkəzi** | Şablonlar, qrup üzrə kütləvi göndəriş, növbə dispetçeri və göndəriş jurnalı |
| **Valideyn Portalı** | Ailə səlahiyyətli (IDOR qorumalı) çoxuşaqlı görünüş, vizual aylıq davamiyyət təqvimi, cədvəl, imtahan qrafiki, ödəniş/qəbz və bildirişlər |
| **Müəllim Kabineti & Mesajlaşma** | Müəllimin şəxsi qrupları/cədvəli + Valideyn–Müəllim birbaşa mesajlaşma sistemi |
| **Bağça Rejimi & Gündəlik Hesabat** | Qidalanma, yuxu dəqiqəsi, əhval-ruhiyyə, fəaliyyətlər və valideynə 1-klik WhatsApp günlük hesabat |
| **Rəhbərlik Analitikası, Audit & RBAC** | Aylıq P&L, davamiyyət trendi, CRM qıfı, qrup performansı, CSV/Çap-HTML eksportu, istifadəçi/rol idarəetməsi və `AuditLog` |

## Texnologiya Stack-i

- **Dil:** Java 21 (LTS)
- **Desktop UI:** JavaFX 21 + CSS tema sistemi (`theme.css`)
- **Verilənlər Bazası:** SQLite (`V1`–`V5` tranzaksional miqrasiyalar + Azərbaycan dilində demo dataset)
- **Çoxdillilik:** Canlı `AZ` / `EN` dil dəyişimi (100% açar pariteti testlə qorunur)
- **Təhlükəsizlik:** PBKDF2-HMAC-SHA256 şifrə hash-ləmə + 5-rollu RBAC (`ADMIN`, `MANAGER`, `TEACHER`, `PARENT`, `STUDENT`)
- **Keyfiyyət & CI:** JUnit 5 vahid və End-to-End inteqrasiya testləri + GitHub Actions CI

## Sürətli Başlanğıc

```bash
# Tam test paketini işə salmaq
mvn test

# Masaüstü tətbiqi işə salmaq
mvn javafx:run
```

## Demo Hesablar

- **Admin:** `admin@edudesk.az` / `admin123`
- **Müəllim:** `aynur.aliyeva@edudesk.az` / `teacher123`
- **Valideyn:** `reshad.hasanov@mail.az` / `parent123`

## Sənədləşmə

- 1-fayllıq brend dəyişimi: [REBRANDING.md](REBRANDING.md)
- Quraşdırma, SQLite yedəkləmə və `jpackage` dağıtımı: [DEPLOYMENT.md](DEPLOYMENT.md)

## Layihə Strukturu

```text
src/main/java/az/edudesk/
├── config/      # BrandConfig (1-fayllıq rebranding) & I18n (AZ/EN)
├── db/          # DatabaseManager, MigrationRunner (V1–V5), DatabaseSeeder
├── model/       # Immutable Java 21 records & enums
├── repository/  # SQLite JDBC sorğuları və aqreqasiya qatı
├── security/    # PasswordHasher, SessionManager, RoleAccessPolicy
├── service/     # RBAC qorumalı biznes məntiqi və bildiriş/eksport xidmətləri
├── ui/          # JavaFX 21 masaüstü ekranları və komponentləri
└── util/        # QrCodeGenerator, ReceiptFormatter, ExamCsvCodec, ExecutiveReportExporter
```
