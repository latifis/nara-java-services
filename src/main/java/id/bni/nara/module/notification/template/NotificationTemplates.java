package id.bni.nara.module.notification.template;

import id.bni.nara.module.notification.model.constants.NotificationEventTypeEnum;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Map;

/**
 * Plain HTML email bodies (no template engine). Every value coming from the payload is HTML-escaped.
 */
public final class NotificationTemplates {

    public record RenderedEmail(String subject, String html) {
    }

    private NotificationTemplates() {
    }

    public static RenderedEmail render(NotificationEventTypeEnum eventType, Map<String, Object> p) {
        return switch (eventType) {
            case TRANSFER_SUCCESS -> new RenderedEmail(
                    "Transfer Berhasil - " + rupiah(p.get("totalAmount")),
                    layout("Transfer Berhasil", new String[][]{
                            {"No. Referensi", str(p.get("refId"))},
                            {"Waktu", str(p.get("executedAt"))},
                            {"Penerima", str(p.get("recipientName"))},
                            {"Bank Tujuan", str(p.get("bankName"))},
                            {"Rekening Tujuan", str(p.get("destAccountMasked"))},
                            {"Rekening Sumber", str(p.get("sourceAccountMasked"))},
                            {"Metode", str(p.get("method"))},
                            {"Nominal", rupiah(p.get("amount"))},
                            {"Biaya Admin", rupiah(p.get("feeAmount"))},
                            {"Total", rupiah(p.get("totalAmount"))}
                    }));
            case EWALLET_TOPUP_SUCCESS -> new RenderedEmail(
                    "Top Up E-Wallet Berhasil - " + rupiah(p.get("totalAmount")),
                    layout("Top Up E-Wallet Berhasil", new String[][]{
                            {"No. Referensi", str(p.get("refId"))},
                            {"Waktu", str(p.get("executedAt"))},
                            {"E-Wallet", str(p.get("provider"))},
                            {"Nomor E-Wallet", str(p.get("walletNumberMasked"))},
                            {"Rekening Sumber", str(p.get("sourceAccountMasked"))},
                            {"Nominal", rupiah(p.get("amount"))},
                            {"Biaya Admin", rupiah(p.get("feeAmount"))},
                            {"Total", rupiah(p.get("totalAmount"))}
                    }));
        };
    }

    private static String layout(String title, String[][] rows) {
        StringBuilder tableRows = new StringBuilder();
        for (String[] row : rows) {
            tableRows.append("""
                    <tr><td style="padding:6px 0;color:#6b7280">%s</td>\
                    <td style="padding:6px 0;text-align:right;font-weight:600">%s</td></tr>
                    """.formatted(escape(row[0]), escape(row[1])));
        }
        return """
                <!DOCTYPE html>
                <html lang="id"><body style="margin:0;background:#f3f4f6;font-family:Arial,sans-serif;color:#111827">
                <div style="max-width:480px;margin:24px auto;background:#ffffff;border-radius:12px;padding:24px">
                  <h2 style="margin:0 0 16px;color:#f15a23">%s</h2>
                  <table style="width:100%%;border-collapse:collapse;font-size:14px">
                %s  </table>
                  <p style="margin:24px 0 0;font-size:12px;color:#6b7280">
                    Email ini dikirim otomatis oleh NARA. Jika Anda tidak merasa melakukan transaksi ini,
                    segera hubungi layanan pelanggan.
                  </p>
                </div>
                </body></html>
                """.formatted(escape(title), tableRows);
    }

    static String rupiah(Object value) {
        if (value == null) {
            return "-";
        }
        try {
            BigDecimal amount = new BigDecimal(value.toString());
            DecimalFormat format = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.of("id", "ID")));
            return "Rp" + format.format(amount);
        } catch (NumberFormatException ex) {
            return value.toString();
        }
    }

    private static String str(Object value) {
        return value == null || value.toString().isBlank() ? "-" : value.toString();
    }

    static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
