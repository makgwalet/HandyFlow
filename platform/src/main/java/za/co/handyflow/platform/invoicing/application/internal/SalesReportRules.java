package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * The sales report: what was invoiced in a period, less the credit notes issued in it, by month or by customer.
 * Pure: the SQL text, the merge and the sums; the service runs the queries.
 */
public final class SalesReportRules {
    private SalesReportRules() {}

    public static final String ZONE = "Africa/Johannesburg";
    public static final int MAX_DAYS = 3700;

    public enum GroupBy { MONTH, CUSTOMER;
        public static GroupBy parse(String s) { return s != null && s.trim().equalsIgnoreCase("customer") ? CUSTOMER : MONTH; } }

    /** One line of the report. {@code key} is "2026-11" by month, or the customer id (null for walk-in clients) by customer. */
    public record Line(String key, long invoices, BigDecimal invoiced, BigDecimal invoicedVat, long creditNotes, BigDecimal credited, BigDecimal creditedVat) {
        public BigDecimal net() { return invoiced.subtract(credited); }
        public BigDecimal netVat() { return invoicedVat.subtract(creditedVat); }
        public BigDecimal netTotal() { return net().add(netVat()); }
    }

    public record Totals(long invoices, BigDecimal invoiced, BigDecimal invoicedVat, long creditNotes, BigDecimal credited, BigDecimal creditedVat, BigDecimal net, BigDecimal netVat, BigDecimal netTotal) {}

    /** What is wrong with the period, or null. The dates are the company's days, both included. */
    public static String problem(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "Choose the first and last day of the period.";
        if (to.isBefore(from)) return "The last day is before the first day.";
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) > MAX_DAYS) return "The period is longer than ten years.";
        return null;
    }

    /** The company's day of an instant column. */
    public static String day(String column) { return "(" + column + " AT TIME ZONE '" + ZONE + "')::date"; }

    private static String key(GroupBy by, String monthColumn, String customerColumn) {
        return by == GroupBy.MONTH ? "to_char(" + day(monthColumn) + ", 'YYYY-MM')" : "CAST(" + customerColumn + " AS text)";
    }

    /** Invoices that went out in the period: drafts and cancelled invoices are not sales. Parameters: tenant, from, to. */
    public static String invoicedSql(GroupBy by) {
        String k = key(by, "issued_at", "customer_id");
        return "SELECT " + k + " AS k, COUNT(*) AS n, COALESCE(SUM(subtotal), 0) AS amt, COALESCE(SUM(vat_total), 0) AS vat FROM invoices "
                + "WHERE tenant_id = ? AND deleted_at IS NULL AND issued_at IS NOT NULL AND status NOT IN ('DRAFT','CANCELLED') "
                + "AND " + day("issued_at") + " BETWEEN ? AND ? GROUP BY " + k;
    }

    /** Credit notes that took effect in the period (not pending or rejected ones), grouped like the invoices. Parameters: tenant, from, to. */
    public static String creditedSql(GroupBy by) {
        String k = key(by, "c.issued_at", "i.customer_id");
        return "SELECT " + k + " AS k, COUNT(*) AS n, COALESCE(SUM(c.subtotal), 0) AS amt, COALESCE(SUM(c.vat_total), 0) AS vat "
                + "FROM credit_notes c JOIN invoices i ON i.id = c.invoice_id AND i.tenant_id = c.tenant_id "
                + "WHERE c.tenant_id = ? AND c.status = 'ISSUED' AND c.issued_at IS NOT NULL AND " + day("c.issued_at") + " BETWEEN ? AND ? GROUP BY " + k;
    }

    public record Part(String key, long n, BigDecimal amount, BigDecimal vat) {}

    /** Puts invoices and credit notes on one line per key; months run oldest first, customers biggest first. */
    public static List<Line> merge(GroupBy by, List<Part> invoiced, List<Part> credited) {
        Map<String, Part> inv = new HashMap<>(), cr = new HashMap<>();
        for (Part p : invoiced) inv.merge(String.valueOf(p.key()), p, SalesReportRules::add);
        for (Part p : credited) cr.merge(String.valueOf(p.key()), p, SalesReportRules::add);
        Set<String> keys = new LinkedHashSet<>(inv.keySet());
        keys.addAll(cr.keySet());
        List<Line> out = new ArrayList<>();
        for (String k : keys) {
            Part i = inv.getOrDefault(k, new Part(k, 0, BigDecimal.ZERO, BigDecimal.ZERO)), c = cr.getOrDefault(k, new Part(k, 0, BigDecimal.ZERO, BigDecimal.ZERO));
            out.add(new Line("null".equals(k) ? null : k, i.n(), i.amount(), i.vat(), c.n(), c.amount(), c.vat()));
        }
        Comparator<Line> order = by == GroupBy.MONTH
                ? Comparator.comparing(Line::key, Comparator.nullsLast(Comparator.naturalOrder()))
                : Comparator.comparing(Line::net).reversed().thenComparing(Line::key, Comparator.nullsLast(Comparator.naturalOrder()));
        out.sort(order);
        return out;
    }

    private static Part add(Part a, Part b) { return new Part(a.key(), a.n() + b.n(), a.amount().add(b.amount()), a.vat().add(b.vat())); }

    public static Totals totals(List<Line> lines) {
        long inv = 0, cn = 0;
        BigDecimal a = BigDecimal.ZERO, av = a, c = a, cv = a;
        for (Line l : lines) { inv += l.invoices(); cn += l.creditNotes(); a = a.add(l.invoiced()); av = av.add(l.invoicedVat()); c = c.add(l.credited()); cv = cv.add(l.creditedVat()); }
        BigDecimal net = a.subtract(c), netVat = av.subtract(cv);
        return new Totals(inv, a, av, cn, c, cv, net, netVat, net.add(netVat));
    }
}
