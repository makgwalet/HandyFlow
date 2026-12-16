package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Phase 2A: how the sales-by report is bounded and merged. Pure, so it can be checked without a database. */
final class PosSalesByRules {

    static final int MAX_DAYS   = 366;
    static final int MAX_GROUPS = 500;

    private PosSalesByRules() {}

    enum GroupBy { TILL, CASHIER;
        static GroupBy parse(String s) {
            if (s == null || s.isBlank()) throw new IllegalArgumentException("Say what to group by: TILL or CASHIER");
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException("Group by TILL or CASHIER"); }
        }
    }

    /** One aggregated line from the database: a group key, a label, how many, the VAT-inclusive total and its VAT. */
    record Row(String key, String label, long count, BigDecimal total, BigDecimal vat) {}

    record Group(String key, String label, long salesCount, BigDecimal salesTotal,
                 long refundCount, BigDecimal refundTotal, BigDecimal netTotal, BigDecimal netVat) {}

    /** Throws with a plain message when the dates cannot be used. */
    static void checkRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) throw new IllegalArgumentException("Give both a from and a to date");
        if (to.isBefore(from)) throw new IllegalArgumentException("The to date is before the from date");
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS)
            throw new IllegalArgumentException("Choose at most " + MAX_DAYS + " days at a time");
    }

    private static BigDecimal n(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** Sales less refunds per group. A group with refunds only is still shown. Biggest net first, then label. */
    static List<Group> merge(List<Row> sales, List<Row> refunds) {
        Map<String, Row> s = new LinkedHashMap<>(), r = new LinkedHashMap<>();
        for (Row x : sales)   s.merge(x.key(), x, PosSalesByRules::add);
        for (Row x : refunds) r.merge(x.key(), x, PosSalesByRules::add);
        Set<String> keys = new LinkedHashSet<>(s.keySet()); keys.addAll(r.keySet());
        List<Group> out = new ArrayList<>();
        for (String k : keys) {
            Row a = s.get(k), b = r.get(k);
            String label = a != null ? a.label() : b.label();
            BigDecimal st = a == null ? BigDecimal.ZERO : n(a.total()), rt = b == null ? BigDecimal.ZERO : n(b.total());
            BigDecimal sv = a == null ? BigDecimal.ZERO : n(a.vat()),   rv = b == null ? BigDecimal.ZERO : n(b.vat());
            out.add(new Group(k, label, a == null ? 0 : a.count(), st, b == null ? 0 : b.count(), rt, st.subtract(rt), sv.subtract(rv)));
        }
        out.sort(Comparator.comparing(Group::netTotal).reversed().thenComparing(g -> g.label() == null ? "" : g.label()));
        return out.size() > MAX_GROUPS ? new ArrayList<>(out.subList(0, MAX_GROUPS)) : out;
    }

    private static Row add(Row a, Row b) {
        return new Row(a.key(), a.label(), a.count() + b.count(), n(a.total()).add(n(b.total())), n(a.vat()).add(n(b.vat())));
    }

    /** Totals across the groups shown. */
    static Group totals(List<Group> g) {
        long sc = 0, rc = 0; BigDecimal st = BigDecimal.ZERO, rt = BigDecimal.ZERO, nv = BigDecimal.ZERO;
        for (Group x : g) { sc += x.salesCount(); rc += x.refundCount(); st = st.add(x.salesTotal()); rt = rt.add(x.refundTotal()); nv = nv.add(x.netVat()); }
        return new Group("ALL", "All", sc, st, rc, rt, st.subtract(rt), nv);
    }
}
