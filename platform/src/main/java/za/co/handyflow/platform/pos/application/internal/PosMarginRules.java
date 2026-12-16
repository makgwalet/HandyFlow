package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Phase 2E: margin per item from the cost kept on each sale line at the time of the sale. Pure.
 * Margin is only worked out on lines that have a cost; revenue on lines with no cost is shown separately and is never
 * guessed at or counted as a 100% margin. Revenue is ex-VAT.
 */
final class PosMarginRules {

    static final int MAX_DAYS   = 366;
    static final int MAX_GROUPS = 500;

    private PosMarginRules() {}

    /** One aggregated line from the database. knownRevenue and knownCost cover only the lines that have a cost. */
    record Row(String key, String label, BigDecimal qty, BigDecimal revenue, BigDecimal knownRevenue, BigDecimal knownCost) {}

    record Group(String key, String label, BigDecimal qty, BigDecimal revenue, BigDecimal unknownCostRevenue,
                 BigDecimal cost, BigDecimal margin, BigDecimal marginPct) {}

    private static BigDecimal n(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static Row add(Row a, Row b) {
        return new Row(a.key(), a.label(), n(a.qty()).add(n(b.qty())), n(a.revenue()).add(n(b.revenue())),
                n(a.knownRevenue()).add(n(b.knownRevenue())), n(a.knownCost()).add(n(b.knownCost())));
    }

    private static Group group(String key, String label, Row s, Row r) {
        BigDecimal qty = n(s == null ? null : s.qty()).subtract(n(r == null ? null : r.qty()));
        BigDecimal rev = n(s == null ? null : s.revenue()).subtract(n(r == null ? null : r.revenue()));
        BigDecimal kRev = n(s == null ? null : s.knownRevenue()).subtract(n(r == null ? null : r.knownRevenue()));
        BigDecimal kCost = n(s == null ? null : s.knownCost()).subtract(n(r == null ? null : r.knownCost()));
        BigDecimal margin = kRev.subtract(kCost);
        BigDecimal pct = kRev.signum() > 0 ? margin.multiply(BigDecimal.valueOf(100)).divide(kRev, 1, RoundingMode.HALF_UP) : null;
        return new Group(key, label, qty, rev, rev.subtract(kRev), kCost, margin, pct);
    }

    /** Sales less returns per item, biggest margin first. Items whose cost is unknown everywhere sort by revenue after the rest. */
    static List<Group> merge(List<Row> sales, List<Row> refunds) {
        Map<String, Row> s = new LinkedHashMap<>(), r = new LinkedHashMap<>();
        for (Row x : sales)   s.merge(x.key(), x, PosMarginRules::add);
        for (Row x : refunds) r.merge(x.key(), x, PosMarginRules::add);
        Set<String> keys = new LinkedHashSet<>(s.keySet()); keys.addAll(r.keySet());
        List<Group> out = new ArrayList<>();
        for (String k : keys) {
            Row a = s.get(k), b = r.get(k);
            out.add(group(k, a != null ? a.label() : b.label(), a, b));
        }
        out.sort(Comparator.comparing(Group::margin).reversed()
                .thenComparing(Comparator.comparing(Group::revenue).reversed())
                .thenComparing(g -> g.label() == null ? "" : g.label()));
        return out.size() > MAX_GROUPS ? new ArrayList<>(out.subList(0, MAX_GROUPS)) : out;
    }

    static Group totals(List<Group> g) {
        BigDecimal qty = BigDecimal.ZERO, rev = BigDecimal.ZERO, unk = BigDecimal.ZERO, cost = BigDecimal.ZERO, margin = BigDecimal.ZERO;
        for (Group x : g) { qty = qty.add(x.qty()); rev = rev.add(x.revenue()); unk = unk.add(x.unknownCostRevenue()); cost = cost.add(x.cost()); margin = margin.add(x.margin()); }
        BigDecimal known = rev.subtract(unk);
        BigDecimal pct = known.signum() > 0 ? margin.multiply(BigDecimal.valueOf(100)).divide(known, 1, RoundingMode.HALF_UP) : null;
        return new Group("ALL", "All", qty, rev, unk, cost, margin, pct);
    }

    /** A cost of zero or less means "not set", not "free": it is treated as unknown. */
    static BigDecimal usableCost(BigDecimal cost) {
        return cost != null && cost.signum() > 0 ? cost : null;
    }
}
