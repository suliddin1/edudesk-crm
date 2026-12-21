package az.edudesk.model;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reusable SMS/WhatsApp message template supporting {@code {{placeholder}}} variable substitution.
 */
public record NotificationTemplate(
        String code,
        String titleAz,
        String titleEn,
        NotificationChannel defaultChannel,
        String bodyTemplate
) {
    public NotificationTemplate {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Template code must not be blank");
        }
        Objects.requireNonNull(defaultChannel, "defaultChannel must not be null");
        if (bodyTemplate == null || bodyTemplate.isBlank()) {
            throw new IllegalArgumentException("bodyTemplate must not be blank");
        }
    }

    public String render(Map<String, String> variables) {
        String rendered = bodyTemplate;
        if (variables != null) {
            for (Map.Entry<String, String> e : variables.entrySet()) {
                String key = "{{" + e.getKey() + "}}";
                String val = e.getValue() != null ? e.getValue() : "";
                rendered = rendered.replace(key, val);
            }
        }
        return rendered;
    }

    public static List<NotificationTemplate> defaultTemplates() {
        return List.of(
                new NotificationTemplate(
                        "ATTENDANCE_ABSENT",
                        "Dərsə Gəlməmə Bildirişi",
                        "Absence Alert",
                        NotificationChannel.WHATSAPP,
                        "Hörmətli {{parentName}}, {{studentName}} {{date}} tarixində {{groupName}} dərsində iştirak etməyib. — {{brandName}}"
                ),
                new NotificationTemplate(
                        "PAYMENT_DEBT_REMINDER",
                        "Ödəniş / Borc Xatırlatması",
                        "Payment & Debt Reminder",
                        NotificationChannel.WHATSAPP,
                        "Hörmətli {{parentName}}, {{studentName}} ({{groupName}}) üçün {{amount}} ödəniş xatırlatması. — {{brandName}}"
                ),
                new NotificationTemplate(
                        "EXAM_RESULT",
                        "İmtahan Nəticəsi",
                        "Exam Result Alert",
                        NotificationChannel.WHATSAPP,
                        "Hörmətli {{parentName}}, {{studentName}} son sınaq imtahanının nəticələri sistemə yükləndi ({{groupName}}). — {{brandName}}"
                ),
                new NotificationTemplate(
                        "SCHEDULE_CHANGE",
                        "Dərs Cədvəli Dəyişikliyi",
                        "Schedule Change Notice",
                        NotificationChannel.SMS,
                        "Diqqət {{parentName}}: {{groupName}} qrupunun dərs vaxtında dəyişiklik edilib ({{date}}). — {{brandName}}"
                ),
                new NotificationTemplate(
                        "GENERAL_ANNOUNCEMENT",
                        "Ümumi Elan",
                        "General Announcement",
                        NotificationChannel.WHATSAPP,
                        "Hörmətli {{parentName}}, {{groupName}} qrupu üzrə vacib elan: {{studentName}} üçün yeni tədris həftəsi başlayır. — {{brandName}}"
                )
        );
    }
}
