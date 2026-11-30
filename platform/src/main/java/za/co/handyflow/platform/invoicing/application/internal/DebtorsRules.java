package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** The debtors report: what each customer owes on open invoices, by how late it is. Pure: the SQL text and the sums; the service runs them. */
public final class DebtorsRules {
    private DebtorsRules() {}

    public static final List<String> OPEN_STATUSES = List.of("ISSUED", "PARTIALLY_PAID", "OVERDUE");

    /** What is owed on an invoice: what it was for less payments, credit notes and write-offs, never below zero. */
    public static final String BALANCE = "GREATEST(total - amount_paid - COALESCE(credited_amount, 0) - COALESCE(written_off_amount, 0), 0)";

    /** Days late. An invoice without a due date counts as not yet due. */
    public static final String LATE = "COALESCE(CAST(? AS date) - due_date, 0)";

    public record Row(UUID customerId, String walkinName, long invoices, BigDecimal current, BigDecimal d30, BigDecimal d60, BigDecimal d90, BigDecimal d90p, BigDecimal total) {
        public BigDecimal overdue() { return d30.add(d60).add(d90).add(d90p); }
    }

    public record Totals(long customers, long invoices, BigDecimal current, BigDecimal d30, BigDecimal d60, BigDecimal d90, BigDecimal d90p, BigDecimal total, BigDecimal overdue) {}

    /** The grouped query. Parameters, in order: today (five times), tenant. Customers first by what they owe; walk-ins are grouped by name. */
    public static String sql() {
        String status = String.join(",", java.util.Collections.nCopies(OPEN_STATUSES.size(), "'%s'")).formatted(OPEN_STATUSES.toArray());
        return "SELECT customer_id, CASE WHEN customer_id IS NULL THEN COALESCE(NULLIF(TRIM(walkin_client_name), ''), 'Walk-in client') END AS walkin_name, COUNT(*) AS n, "
                + "COALESCE(SUM(bal) FILTER (WHERE late <= 0), 0) AS cur, COALESCE(SUM(bal) FILTER (WHERE late BETWEEN 1 AND 30), 0) AS d30, "
                + "COALESCE(SUM(bal) FILTER (WHERE late BETWEEN 31 AND 60), 0) AS d60, COALESCE(SUM(bal) FILTER (WHERE late BETWEEN 61 AND 90), 0) AS d90, "
                + "COALESCE(SUM(bal) FILTER (WHERE late > 90), 0) AS d90p, COALESCE(SUM(bal), 0) AS total "
                + "FROM (SELECT customer_id, walkin_client_name, " + BALANCE + " AS bal, " + LATE + " AS late FROM invoices "
                + "WHERE tenant_id = ? AND deleted_at IS NULL AND status IN (" + status + ")) x "
                + "WHERE bal > 0 GROUP BY customer_id, CASE WHEN customer_id IS NULL THEN COALESCE(NULLIF(TRIM(walkin_client_name), ''), 'Walk-in client') END "
                + "ORDER BY total DESC, customer_id";
    }

    public static Totals totals(List<Row> rows) {
        BigDecimal cur = BigDecimal.ZERO, d30 = cur, d60 = cur, d90 = cur, d90p = cur, total = cur;
        long invoices = 0;
        for (Row r : rows) {
            cur = cur.add(r.current()); d30 = d30.add(r.d30()); d60 = d60.add(r.d60()); d90 = d90.add(r.d90()); d90p = d90p.add(r.d90p());
            total = total.add(r.total()); invoices += r.invoices();
        }
        return new Totals(rows.size(), invoices, cur, d30, d60, d90, d90p, total, d30.add(d60).add(d90).add(d90p));
    }

    /** The share of what is owed that is late, as a whole percent (0 when nothing is owed). */
    public static int overduePercent(Totals t) {
        if (t.total().signum() <= 0) return 0;
        return t.overdue().multiply(BigDecimal.valueOf(100)).divide(t.total(), 0, java.math.RoundingMode.HALF_UP).intValue();
    }
}
