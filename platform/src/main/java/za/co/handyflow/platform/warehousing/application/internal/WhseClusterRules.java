package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

/** Cluster picking on a released wave: one walk, one tote per order. Totes are a guide only; picks are still recorded per order. Pure, no database. */
public final class WhseClusterRules {
    private WhseClusterRules() {}

    public record OrderRef(UUID orderId, String reference) {}
    /** Tote 1, 2, 3 ... for an order of the wave. */
    public record Tote(int number, UUID orderId, String orderReference) {}
    public record ToteQty(int tote, UUID orderId, String orderReference, UUID taskId, BigDecimal qty, BigDecimal qtyDone, String status) {}
    /** One stop on the walk with the quantity to drop into each tote. */
    public record Stop(int stop, WhseWaveRules.PickLine line, List<ToteQty> totes) {}
    public record ToteTotal(int tote, UUID orderId, String orderReference, int stops, BigDecimal units, BigDecimal unitsDone) {}

    /** Totes are numbered by order reference (then order id), so the numbers do not depend on the order the orders were added. */
    public static List<Tote> assignTotes(List<OrderRef> orders) {
        List<OrderRef> sorted = new ArrayList<>(orders);
        sorted.sort(Comparator.comparing((OrderRef o) -> o.reference() == null ? "" : o.reference()).thenComparing(o -> o.orderId().toString()));
        List<Tote> out = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) out.add(new Tote(i + 1, sorted.get(i).orderId(), sorted.get(i).reference()));
        return out;
    }

    /** Only a released wave has pick tasks to walk. */
    public static void requireReleased(String status) {
        if (!"RELEASED".equals(status)) throw new IllegalStateException("Only a released wave has a cluster pick list; this one is " + status.toLowerCase(java.util.Locale.ROOT) + ".");
    }

    /** The combined list with each order's share shown against its tote, stops numbered from 1 in walking order. */
    public static List<Stop> stops(List<WhseWaveRules.PickLine> lines, List<Tote> totes) {
        Map<UUID, Tote> byOrder = new HashMap<>();
        for (Tote t : totes) byOrder.put(t.orderId(), t);
        List<Stop> out = new ArrayList<>();
        int n = 1;
        for (WhseWaveRules.PickLine l : lines) {
            List<ToteQty> q = new ArrayList<>();
            for (WhseWaveRules.OrderShare s : l.orders()) {
                Tote t = byOrder.get(s.orderId());
                if (t == null) throw new IllegalStateException("A pick task belongs to an order that is not in the wave.");
                q.add(new ToteQty(t.number(), s.orderId(), t.orderReference(), s.taskId(), s.qty(), s.qtyDone(), s.status()));
            }
            q.sort(Comparator.comparingInt(ToteQty::tote));
            out.add(new Stop(n++, l, q));
        }
        return out;
    }

    /** Per tote: how many stops it appears at and how many units go into it. Every tote of the wave is listed, even one with nothing to pick. */
    public static List<ToteTotal> totals(List<Tote> totes, List<Stop> stops) {
        List<ToteTotal> out = new ArrayList<>();
        for (Tote t : totes) {
            int count = 0;
            BigDecimal units = BigDecimal.ZERO, done = BigDecimal.ZERO;
            for (Stop s : stops) for (ToteQty q : s.totes()) {
                if (q.tote() != t.number()) continue;
                count++;
                units = units.add(q.qty());
                done = done.add(q.qtyDone());
            }
            out.add(new ToteTotal(t.number(), t.orderId(), t.orderReference(), count, units, done));
        }
        return out;
    }
}
