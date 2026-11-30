# EduDesk CRM

Tədris mərkəzləri, kurslar və bağçalar üçün **Java 21 + JavaFX 21** əsaslı masaüstü (desktop) idarəetmə və CRM platforması.

## Əsas Modullar

- **Tələbə və Müəllim Bazası** — vahid profil, valideyn əlaqələri, qrup bağlantısı, unikal QR ID kartı
- **Dərs Cədvəli** — həftəlik/günlük cədvəl, müəllim və otaq kəsişməsinin avtomatik yoxlanması
- **Davamiyyət Sistemi** — QR kod və manual qeydiyyat, qrup/tələbə üzrə davamiyyət analitikası
- **Maliyyə və Ödənişlər (AZN)** — ödəniş planları, borc xəbərdarlıqları, qəbz çapı, müəllim əmək haqqı hesablanması
- **Sınaq və İmtahanlar** — imtahan nəticələri, CSV idxal/eksport, tələbə inkişaf dinamikası qrafikləri
- **CRM və Satış** — potensial tələbələr (Lead) Kanban lövhəsi, zəng/görüş qeydiyyatı, bir kliklə tələbəyə çevirmə
- **SMS / WhatsApp Bildirişləri** — şablonlar, avtomatik borc və davamiyyət xəbərdarlıqları, göndəriş jurnalı
- **Valideyn / Müəllim Görünüşü və Bağça Rejimi** — gündəlik hesabatlar və birbaşa mesajlaşma

## Texnologiya Stack-i

- **Dil:** Java 21 (LTS)
- **Desktop UI:** JavaFX 21 + CSS tema sistemi
- **Build:** Apache Maven 3.9+
- **Verilənlər Bazası:** SQLite (lokal, sıfır konfiqurasiya)
- **Test:** JUnit 5

## İşə Salma

```bash
# Testləri işə salmaq
mvn test

# Masaüstü tətbiqi işə salmaq
mvn javafx:run
```

## Arxitektura

```text
src/main/java/az/edudesk/
├── config/      # Brend, tema və çoxdillilik (AZ / EN)
├── model/       # Domain modelləri
├── db/          # SQLite bağlantı və miqrasiyalar
├── repository/  # Verilənlər bazası əməliyyatları
├── service/     # Biznes məntiqi
└── ui/          # JavaFX ekranları və komponentləri
```
