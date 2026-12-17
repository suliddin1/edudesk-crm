package az.edudesk.util;

import az.edudesk.config.BrandConfig;
import az.edudesk.model.PaymentEntry;
import az.edudesk.model.PaymentMethod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Generates branded plain-text and print-ready HTML5 tuition payment receipts
 * using the active {@link BrandConfig}.
 */
public final class ReceiptFormatter {

    private ReceiptFormatter() {
    }

    public static String formatPlainText(PaymentEntry entry) {
        Objects.requireNonNull(entry, "entry must not be null");
        BrandConfig brand = BrandConfig.get();
        String divider = "================================================";
        String subDivider = "------------------------------------------------";

        StringBuilder sb = new StringBuilder();
        sb.append(divider).append('\n');
        sb.append("  ").append(brand.getAppName()).append(" — ÖDƏNİŞ QƏBZİ / RECEIPT\n");
        sb.append("  ").append(entry.branchName()).append('\n');
        sb.append(divider).append('\n');
        sb.append(String.format("Qəbz № / Receipt:   %s%n", entry.receiptNo()));
        sb.append(String.format("Tarix / Date:       %s%n", safe(entry.paidAt(), "—")));
        sb.append(String.format("Dövr / Month:       %s%n", entry.billingMonth()));
        sb.append(subDivider).append('\n');
        sb.append(String.format("Tələbə / Student:   %s%n", entry.studentName()));
        if (entry.parentName() != null && !entry.parentName().isBlank()) {
            sb.append(String.format("Valideyn / Parent:  %s (%s)%n", entry.parentName(), safe(entry.parentPhone(), "")));
        }
        sb.append(String.format("Qrup / Group:       %s%n", safe(entry.groupName(), "—")));
        sb.append(String.format("Ödəniş üsulu:       %s%n", methodLabelAz(entry.method())));
        sb.append(subDivider).append('\n');
        sb.append(String.format("MƏBLƏĞ / AMOUNT:    %s%n", brand.formatMoney(entry.amountAzn())));
        if (entry.notes() != null && !entry.notes().isBlank()) {
            sb.append(subDivider).append('\n');
            sb.append("Qeyd / Notes: ").append(entry.notes()).append('\n');
        }
        sb.append(divider).append('\n');
        sb.append("Əlaqə: ").append(brand.getSupportPhone()).append(" | ").append(brand.getSupportEmail()).append('\n');
        sb.append("Təşəkkür edirik! / Thank you for your payment!\n");
        return sb.toString();
    }

    public static String formatPrintableHtml(PaymentEntry entry) {
        Objects.requireNonNull(entry, "entry must not be null");
        BrandConfig brand = BrandConfig.get();
        String primary = escapeHtml(brand.getPrimaryColorHex());

        return """
                <!DOCTYPE html>
                <html lang="az">
                <head>
                  <meta charset="UTF-8">
                  <title>%s — %s</title>
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #F8FAFC; color: #0F172A; margin: 0; padding: 24px; }
                    .receipt { max-width: 640px; margin: 0 auto; background: #FFFFFF; border: 1px solid #E2E8F0; border-radius: 12px; padding: 32px; box-shadow: 0 4px 18px rgba(15,23,42,0.06); }
                    .header { display: flex; justify-content: space-between; align-items: flex-start; border-bottom: 2px solid %s; padding-bottom: 16px; margin-bottom: 20px; }
                    .brand { font-size: 22px; font-weight: 800; color: %s; margin: 0; }
                    .tagline { font-size: 12px; color: #64748B; margin-top: 4px; }
                    .badge { background: #EFF6FF; color: %s; font-family: monospace; font-weight: 700; padding: 6px 12px; border-radius: 6px; font-size: 13px; }
                    table { width: 100%%; border-collapse: collapse; margin: 16px 0; }
                    td { padding: 10px 6px; border-bottom: 1px solid #F1F5F9; font-size: 14px; }
                    td.label { color: #64748B; width: 40%%; }
                    td.val { font-weight: 600; text-align: right; }
                    .total-row td { border-top: 2px solid #0F172A; border-bottom: none; font-size: 18px; font-weight: 800; padding-top: 14px; }
                    .signatures { display: flex; justify-content: space-between; margin-top: 40px; font-size: 12px; color: #64748B; }
                    .sig-line { width: 42%%; border-top: 1px dashed #94A3B8; padding-top: 6px; text-align: center; }
                    .footer { margin-top: 28px; text-align: center; font-size: 11px; color: #94A3B8; }
                    @media print { body { background: #FFFFFF; padding: 0; } .receipt { box-shadow: none; border: none; } }
                  </style>
                </head>
                <body>
                  <div class="receipt">
                    <div class="header">
                      <div>
                        <h1 class="brand">%s</h1>
                        <div class="tagline">%s • %s</div>
                      </div>
                      <div class="badge">%s</div>
                    </div>
                    <table>
                      <tr><td class="label">Ödəniş tarixi / Paid at</td><td class="val">%s</td></tr>
                      <tr><td class="label">Tələbə / Student</td><td class="val">%s</td></tr>
                      <tr><td class="label">Valideyn / Parent</td><td class="val">%s</td></tr>
                      <tr><td class="label">Tədris qrupu / Group</td><td class="val">%s</td></tr>
                      <tr><td class="label">Hesablaşma ayı / Billing Month</td><td class="val">%s</td></tr>
                      <tr><td class="label">Ödəniş üsulu / Method</td><td class="val">%s</td></tr>
                      <tr><td class="label">Qeyd / Notes</td><td class="val">%s</td></tr>
                      <tr class="total-row"><td>YEKUN ÖDƏNİŞ / TOTAL</td><td class="val">%s</td></tr>
                    </table>
                    <div class="signatures">
                      <div class="sig-line">Kassir / Administrator</div>
                      <div class="sig-line">Valideyn / Ödəyici</div>
                    </div>
                    <div class="footer">%s • %s</div>
                  </div>
                </body>
                </html>
                """.formatted(
                escapeHtml(brand.getAppName()),
                escapeHtml(entry.receiptNo()),
                primary,
                primary,
                primary,
                escapeHtml(brand.getAppName()),
                escapeHtml(entry.branchName()),
                escapeHtml(brand.getTagline()),
                escapeHtml(entry.receiptNo()),
                escapeHtml(safe(entry.paidAt(), "—")),
                escapeHtml(entry.studentName()),
                escapeHtml(formatParent(entry)),
                escapeHtml(safe(entry.groupName(), "—")),
                escapeHtml(entry.billingMonth()),
                escapeHtml(methodLabelAz(entry.method())),
                escapeHtml(safe(entry.notes(), "—")),
                escapeHtml(brand.formatMoney(entry.amountAzn())),
                escapeHtml(brand.getSupportPhone()),
                escapeHtml(brand.getSupportEmail())
        );
    }

    public static Path exportReceiptHtmlToFile(PaymentEntry entry, Path outputPath) throws IOException {
        Objects.requireNonNull(outputPath, "outputPath must not be null");
        Files.writeString(outputPath, formatPrintableHtml(entry), StandardCharsets.UTF_8);
        return outputPath;
    }

    private static String formatParent(PaymentEntry entry) {
        if (entry.parentName() == null || entry.parentName().isBlank()) {
            return safe(entry.parentPhone(), "—");
        }
        return entry.parentName() + " (" + safe(entry.parentPhone(), "") + ")";
    }

    private static String methodLabelAz(PaymentMethod method) {
        return switch (method) {
            case CASH -> "Nağd (CASH)";
            case CARD -> "Bank Kartı (CARD)";
            case BANK_TRANSFER -> "Bank Köçürməsi (BANK_TRANSFER)";
        };
    }

    private static String safe(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
