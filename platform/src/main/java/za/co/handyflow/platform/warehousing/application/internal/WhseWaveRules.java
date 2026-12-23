package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Pick waves: the rules and the combined pick list. Pure, no database. */
public final class WhseWaveRules {
    private WhseWaveRules() {}

    public static final int MAX_ORDERS = 50;

    /** WVE00001, WVE00002, ... */
    public static String numberFor(long next) {
        if (next < 1 || next > 99_999_999L) throw new IllegalStateException("Wave numbers have run out.");
        return "WVE" + String.format("%05d", next);
    }

    public static void checkOrders(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) throw new IllegalArgumentException("Choose at least one order.");
        if (ids.size() > MAX_ORDERS) throw new IllegalArgumentException("A wave can hold at most " + MAX_ORDERS + " orders.");
        if (new LinkedHashSet<>(ids).size() != ids.size()) throw new IllegalArgumentException("The same order is chosen twice.");
    }

    public static void checkNotes(String notes) {
        if (notes != null && notes.length() > 1000) throw new IllegalArgumentException("The notes can be at most 1000 characters.");
    }

    /** Only a wave that is still a draft can be changed, released or cancelled. */
    public static void requireDraft(String status, String what) {
        if (!"DRAFT".equals(status)) throw new IllegalStateException("Only a draft wave can be " + what + "; this one is " + status.toLowerCase(java.util.Locale.ROOT) + ".");
    }

    /** An order can join a wave only while it is PENDING (nothing allocated yet). */
    public static void requirePending(String orderReference, String status) {
        if (!"PENDING".equals(status)) throw new IllegalStateException("Order " + (orderReference == null ? "" : orderReference + " ") + "is " + status.toLowerCase(java.util.Locale.ROOT) + "; only pending orders can join a wave.");
    }

    /** One pick task of one order. */
    public record Task(UUID taskId, UUID orderId, String orderReference, UUID itemId, String sku, String description, UUID lotId, String lotNumber,
                       UUID locationId, String locationCode, Integer pickSequence, BigDecimal qty, BigDecimal qtyDone, String status) {}

    public record OrderShare(UUID taskId, UUID orderId, String orderReference, BigDecimal qty, BigDecimal qtyDone, String status) {}

    /** One stop on the combined walk: take this much of this item (and lot) from this location, for these orders. */
    public record PickLine(UUID itemId, String sku, String description, UUID lotId, String lotNumber, UUID locationId, String locationCode, Integer pickSequence,
                           BigDecimal qty, BigDecimal qtyDone, List<OrderShare> orders) {}

    /**
     * Combines the orders' pick tasks into one list: the same item, lot and location become one stop with the orders' shares listed under it.
     * Cancelled tasks are left out. Stops are in walking order (locations without a walking order last), then by location code, SKU and lot.
     */
    public static List<PickLine> combine(List<Task> tasks) {
        Map<String, List<Task>> groups = new LinkedHashMap<>();
        for (Task t : tasks) {
            if ("CANCELLED".equals(t.status())) continue;
            groups.computeIfAbsent(t.itemId() + "|" + t.lotId() + "|" + t.locationId(), k -> new ArrayList<>()).add(t);
        }
        List<PickLine> out = new ArrayList<>();
        for (List<Task> g : groups.values()) {
            Task f = g.get(0);
            BigDecimal qty = BigDecimal.ZERO, done = BigDecimal.ZERO;
            List<OrderShare> shares = new ArrayList<>();
            for (Task t : g) {
                qty = qty.add(t.qty());
                done = done.add(t.qtyDone());
                shares.add(new OrderShare(t.taskId(), t.orderId(), t.orderReference(), t.qty(), t.qtyDone(), t.status()));
            }
            shares.sort(Comparator.comparing((OrderShare s) -> s.orderReference() == null ? "" : s.orderReference()));
            out.add(new PickLine(f.itemId(), f.sku(), f.description(), f.lotId(), f.lotNumber(), f.locationId(), f.locationCode(), f.pickSequence(), qty, done, shares));
        }
        out.sort(Comparator.comparing((PickLine l) -> l.pickSequence() == null ? Integer.MAX_VALUE : l.pickSequence())
                .thenComparing(l -> l.locationCode() == null ? "" : l.locationCode())
                .thenComparing(l -> l.sku() == null ? "" : l.sku())
                .thenComparing(l -> l.lotNumber() == null ? "" : l.lotNumber()));
        return out;
    }
}
