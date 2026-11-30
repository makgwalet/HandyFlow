package za.co.handyflow.platform.security.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Webhook event names and bodies for invoicing (chunk 94). Pure rules: the listener only hands events to these and sends the result through the
 * existing signed, retrying webhook delivery. The body carries ids, numbers and rand amounts, never customer contact details.
 */
public final class InvoicingWebhookRules {

    public static final String INVOICE_ISSUED = "INVOICE_ISSUED";
    public static final String INVOICE_PAYMENT = "INVOICE_PAYMENT_RECORDED";
    public static final String INVOICE_VOIDED = "INVOICE_VOIDED";
    public static final String CREDIT_NOTE_ISSUED = "CREDIT_NOTE_ISSUED";
    public static final String RECEIPT_RECORDED = "RECEIPT_RECORDED";

    /** What a subscription can ask for. */
    public static final List<String> EVENTS = List.of(INVOICE_ISSUED, INVOICE_PAYMENT, INVOICE_VOIDED, CREDIT_NOTE_ISSUED, RECEIPT_RECORDED);

    private InvoicingWebhookRules() {}

    /** A JSON object from ordered pairs; values may be null, numbers, booleans or text. Amounts print with two decimals. */
    public static String json(String event, Instant at, Map<String, Object> data) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("event", event);
        m.put("occurredAt", at == null ? null : at.toString());
        m.put("data", data);
        StringBuilder sb = new StringBuilder();
        write(sb, m);
        return sb.toString();
    }

    public static Map<String, Object> invoiceIssued(Object invoiceId, String number, Object customerId, BigDecimal subtotal, BigDecimal vat, BigDecimal total) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("invoiceId", str(invoiceId)); d.put("invoiceNumber", number); d.put("customerId", str(customerId));
        d.put("subtotal", subtotal); d.put("vatTotal", vat); d.put("total", total);
        return d;
    }

    public static Map<String, Object> invoicePayment(Object invoiceId, String number, BigDecimal amountPaid) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("invoiceId", str(invoiceId)); d.put("invoiceNumber", number); d.put("amountPaid", amountPaid);
        return d;
    }

    public static Map<String, Object> invoiceVoided(Object invoiceId, String number, Object voidedOn) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("invoiceId", str(invoiceId)); d.put("invoiceNumber", number); d.put("voidedOn", str(voidedOn));
        return d;
    }

    public static Map<String, Object> creditNote(Object id, String number, Object invoiceId, String invoiceNumber, BigDecimal subtotal, BigDecimal vat, BigDecimal total) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("creditNoteId", str(id)); d.put("creditNoteNumber", number); d.put("invoiceId", str(invoiceId)); d.put("invoiceNumber", invoiceNumber);
        d.put("subtotal", subtotal); d.put("vatTotal", vat); d.put("total", total);
        return d;
    }

    public static Map<String, Object> receipt(Object id, String number, Object customerId, BigDecimal amount, Object receivedOn, String reference, String invoiceNumbers) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("receiptId", str(id)); d.put("receiptNumber", number); d.put("customerId", str(customerId));
        d.put("amount", amount); d.put("receivedOn", str(receivedOn)); d.put("reference", reference); d.put("invoiceNumbers", invoiceNumbers);
        return d;
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }

    @SuppressWarnings("unchecked")
    private static void write(StringBuilder sb, Object v) {
        if (v == null) { sb.append("null"); }
        else if (v instanceof Map<?, ?> m) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> e : ((Map<String, Object>) m).entrySet()) {
                if (!first) sb.append(',');
                first = false;
                text(sb, e.getKey()); sb.append(':'); write(sb, e.getValue());
            }
            sb.append('}');
        }
        else if (v instanceof BigDecimal b) { sb.append(b.setScale(2, RoundingMode.HALF_UP).toPlainString()); }
        else if (v instanceof Number || v instanceof Boolean) { sb.append(v); }
        else { text(sb, v.toString()); }
    }

    private static void text(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> { if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c); }
            }
        }
        sb.append('"');
    }
}
