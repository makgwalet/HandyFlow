package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Filtering and totals for the receipts list, decided on the server so they cover every receipt. Pure: builds SQL text and parameters, adds up totals. */
public final class ReceiptListRules {
    private ReceiptListRules() {}

    public static final List<String> KINDS = List.of("PAYMENT", "CREDIT_NOTE", "CARRIED_OVERPAYMENT");

    /** {@code kind}: a receipt kind or ALL. {@code unusedOnly}: only receipts with credit still left to use. */
    public record Filter(String kind, UUID customerId, LocalDate from, LocalDate to, String q, boolean unusedOnly) {}

    public record Where(String sql, List<Object> params) {}

    /** One receipt as the list shows it. {@code unused} is what is left after allocations and refunds. */
    public record Row(UUID id, String receiptNumber, UUID customerId, String kind, BigDecimal amount, BigDecimal allocated, BigDecimal unused,
                      LocalDate receivedOn, String method, String reference) {}

    public record Summary(long count, BigDecimal received, BigDecimal allocated, BigDecimal unused) {}

    public static String kindOrNull(String kind) {
        if (kind == null || kind.isBlank() || "ALL".equalsIgnoreCase(kind.trim())) return null;
        String k = kind.trim().toUpperCase(Locale.ROOT);
        if (!KINDS.contains(k)) throw new IllegalArgumentException("Unknown receipt kind: " + kind);
        return k;
    }

    public static Where where(UUID tenantId, Filter f) {
        StringBuilder sql = new StringBuilder("tenant_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(tenantId);
        String kind = kindOrNull(f.kind());
        if (kind != null) { sql.append(" AND kind = ?"); params.add(kind); }
        if (f.customerId() != null) { sql.append(" AND customer_id = ?"); params.add(f.customerId()); }
        if (f.from() != null) { sql.append(" AND received_on >= ?"); params.add(java.sql.Date.valueOf(f.from())); }
        if (f.to() != null) { sql.append(" AND received_on <= ?"); params.add(java.sql.Date.valueOf(f.to())); }
        if (f.unusedOnly()) sql.append(" AND amount > allocated");
        if (f.q() != null && !f.q().isBlank()) {
            String p = InvoiceListRules.likePattern(f.q());
            sql.append(" AND (LOWER(receipt_number) LIKE ? ESCAPE '\\' OR LOWER(COALESCE(reference, '')) LIKE ? ESCAPE '\\')");
            params.add(p); params.add(p);
        }
        return new Where(sql.toString(), params);
    }

    private static final Map<String, String> SORTABLE = Map.of("receivedOn", "received_on", "receiptNumber", "receipt_number", "amount", "amount", "createdAt", "created_at");

    public static String orderBy(String property, boolean ascending) {
        String column = SORTABLE.get(property == null ? "" : property);
        if (column == null) { column = "received_on"; ascending = false; }
        return " ORDER BY " + column + (ascending ? " ASC" : " DESC") + ", id " + (ascending ? "ASC" : "DESC");
    }

    public static Summary summarise(List<Row> rows) {
        BigDecimal r = BigDecimal.ZERO, a = BigDecimal.ZERO, u = BigDecimal.ZERO;
        for (Row x : rows) { r = r.add(x.amount()); a = a.add(x.allocated()); u = u.add(x.unused()); }
        return new Summary(rows.size(), r, a, u);
    }
}
