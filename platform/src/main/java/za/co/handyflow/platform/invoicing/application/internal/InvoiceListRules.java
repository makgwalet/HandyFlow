package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Filtering and totals for the invoice list, decided on the server so they cover every invoice, not just the newest 200 the screen loads.
 * Pure: it builds the SQL text and parameters and adds up the totals; the service runs them.
 */
public final class InvoiceListRules {
    private InvoiceListRules() {}

    public static final List<String> OPEN = List.of("ISSUED", "PARTIALLY_PAID", "OVERDUE");
    private static final List<String> ALL = List.of("DRAFT", "ISSUED", "PARTIALLY_PAID", "PAID", "OVERPAID", "OVERDUE", "CANCELLED", "WRITTEN_OFF");

    /** What to narrow the list to. Every part is optional. {@code status} is a status name, OPEN (owing something) or ALL. */
    public record Filter(String status, UUID customerId, LocalDate from, LocalDate to, String q, List<UUID> branchIds) {
        /** Without a branch limit. */
        public Filter(String status, UUID customerId, LocalDate from, LocalDate to, String q) {
            this(status, customerId, from, to, q, null);
        }

        public boolean isEmpty() {
            return statusOrNull(status) == null && customerId == null && from == null && to == null && (q == null || q.isBlank())
                    && (branchIds == null || branchIds.isEmpty());
        }
    }

    public record Where(String sql, List<Object> params) {}

    private static String statusOrNull(String s) {
        return s == null || s.isBlank() || "ALL".equalsIgnoreCase(s.trim()) ? null : s.trim().toUpperCase(java.util.Locale.ROOT);
    }

    /** The statuses a filter stands for, or null for all of them. Throws for a name that is not a status. */
    public static List<String> statuses(String status) {
        String s = statusOrNull(status);
        if (s == null) return null;
        if ("OPEN".equals(s)) return OPEN;
        if (!ALL.contains(s)) throw new IllegalArgumentException("Unknown invoice status: " + status);
        return List.of(s);
    }

    /** A LIKE pattern that matches the text anywhere, with the characters LIKE treats as wildcards taken literally. */
    public static String likePattern(String q) {
        String t = q.trim().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + t + "%";
    }

    /** The WHERE clause (after the tenant and not-deleted checks) for a filter. Dates are the company's own days, inclusive. */
    public static Where where(UUID tenantId, Filter f, ZoneId zone) {
        StringBuilder sql = new StringBuilder("tenant_id = ? AND deleted_at IS NULL");
        List<Object> params = new ArrayList<>();
        params.add(tenantId);
        List<String> statuses = statuses(f.status());
        if (statuses != null) {
            sql.append(" AND status IN (").append(String.join(",", java.util.Collections.nCopies(statuses.size(), "?"))).append(")");
            params.addAll(statuses);
        }
        if (f.customerId() != null) { sql.append(" AND customer_id = ?"); params.add(f.customerId()); }
        if (f.branchIds() != null && !f.branchIds().isEmpty()) {
            sql.append(" AND branch_id IN (").append(String.join(",", java.util.Collections.nCopies(f.branchIds().size(), "?"))).append(")");
            params.addAll(f.branchIds());
        }
        if (f.from() != null) { sql.append(" AND COALESCE(issued_at, created_at) >= ?"); params.add(Timestamp.from(f.from().atStartOfDay(zone).toInstant())); }
        if (f.to() != null) { sql.append(" AND COALESCE(issued_at, created_at) < ?"); params.add(Timestamp.from(f.to().plusDays(1).atStartOfDay(zone).toInstant())); }
        if (f.q() != null && !f.q().isBlank()) {
            String p = likePattern(f.q());
            sql.append(" AND (LOWER(invoice_number) LIKE ? ESCAPE '\\' OR LOWER(COALESCE(title, '')) LIKE ? ESCAPE '\\'"
                    + " OR LOWER(COALESCE(customer_reference, '')) LIKE ? ESCAPE '\\' OR LOWER(COALESCE(walkin_client_name, '')) LIKE ? ESCAPE '\\')");
            for (int i = 0; i < 4; i++) params.add(p);
        }
        return new Where(sql.toString(), params);
    }

    private static final Map<String, String> SORTABLE = Map.of(
            "createdAt", "created_at", "issuedAt", "issued_at", "dueDate", "due_date", "total", "total",
            "invoiceNumber", "invoice_number", "status", "status");

    /** An ORDER BY for a sort property the list allows (anything else is newest first), with the id as a tie-break so pages never overlap. */
    public static String orderBy(String property, boolean ascending) {
        String column = SORTABLE.get(property == null ? "" : property);
        if (column == null) { column = "created_at"; ascending = false; }
        return " ORDER BY " + column + (ascending ? " ASC" : " DESC") + " NULLS LAST, id";
    }

    // ---- totals ----

    /** One status's invoices, added up. {@code balance} is the sum of each invoice's own balance, which is never below zero. */
    public record StatusRow(String status, long count, BigDecimal total, BigDecimal paid, BigDecimal balance) {}

    public record Summary(long total, long drafts, BigDecimal outstanding, long outstandingCount, BigDecimal overdueValue, long overdueCount,
                          BigDecimal collected, BigDecimal billed, long paidCount, Map<String, Long> byStatus) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /**
     * The headline figures of the invoice list, the same ones the screen used to add up from the rows it had loaded:
     * outstanding and overdue are balances owing; collected and billed count every invoice that is not a draft or voided.
     */
    public static Summary summarise(List<StatusRow> rows) {
        long total = 0, drafts = 0, outstandingCount = 0, overdueCount = 0, paidCount = 0;
        BigDecimal outstanding = BigDecimal.ZERO, overdue = BigDecimal.ZERO, collected = BigDecimal.ZERO, billed = BigDecimal.ZERO;
        Map<String, Long> by = new LinkedHashMap<>();
        for (StatusRow r : rows) {
            total += r.count();
            by.merge(r.status(), r.count(), Long::sum);
            if ("DRAFT".equals(r.status())) drafts += r.count();
            if ("PAID".equals(r.status())) paidCount += r.count();
            if (OPEN.contains(r.status())) { outstanding = outstanding.add(nz(r.balance())); outstandingCount += r.count(); }
            if ("OVERDUE".equals(r.status())) { overdue = overdue.add(nz(r.balance())); overdueCount += r.count(); }
            if (!"DRAFT".equals(r.status()) && !"CANCELLED".equals(r.status())) { collected = collected.add(nz(r.paid())); billed = billed.add(nz(r.total())); }
        }
        return new Summary(total, drafts, outstanding, outstandingCount, overdue, overdueCount, collected, billed, paidCount, by);
    }
}
