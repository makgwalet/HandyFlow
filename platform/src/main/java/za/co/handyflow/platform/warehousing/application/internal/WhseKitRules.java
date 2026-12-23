package za.co.handyflow.platform.warehousing.application.internal;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Kitting rules. Pure, no database. A recipe says how many of each component go into one kit; a build says which stock the components were taken from.
 * The components picked for each recipe line must add up to exactly what the kits need: nothing short, nothing extra.
 */
public final class WhseKitRules {
    private WhseKitRules() {}

    public static final int MAX_COMPONENTS = 50;
    public static final int MAX_KITS = 100000;
    public static final int MAX_PICKS = 200;

    public record RecipeLine(UUID componentItemId, BigDecimal qtyPerKit) {}
    public record Pick(UUID componentItemId, UUID lotId, UUID locationId, BigDecimal qty) {}

    public static String numberFor(long next) { return "KIT" + String.format("%05d", next); }

    public static void checkRecipe(UUID kitItemId, List<RecipeLine> lines) {
        if (kitItemId == null) throw new IllegalArgumentException("Choose the item the kit is sold as.");
        if (lines == null || lines.isEmpty()) throw new IllegalArgumentException("Add at least one component.");
        if (lines.size() > MAX_COMPONENTS) throw new IllegalArgumentException("A kit can have at most " + MAX_COMPONENTS + " components.");
        Set<UUID> seen = new HashSet<>();
        for (RecipeLine l : lines) {
            if (l.componentItemId() == null) throw new IllegalArgumentException("Every component needs an item.");
            if (l.componentItemId().equals(kitItemId)) throw new IllegalArgumentException("A kit cannot be a component of itself.");
            WhseTransferRules.checkQty(l.qtyPerKit());
            if (!seen.add(l.componentItemId())) throw new IllegalArgumentException("The same component is on two lines. Combine them into one.");
        }
    }

    /** The finished kit is a plain item for now: no lots, no serials. */
    public static void checkKitItem(String sku, boolean lotTracked, boolean serialTracked) {
        if (serialTracked) throw new IllegalArgumentException(sku + " is serial-tracked. A serial-tracked item cannot be built as a kit yet.");
        if (lotTracked) throw new IllegalArgumentException(sku + " is lot-tracked. A lot-tracked item cannot be built as a kit yet.");
    }

    /** Whole kits only, at least one. */
    public static void checkKits(BigDecimal kits) {
        if (kits == null || kits.signum() <= 0) throw new IllegalArgumentException("Build at least one kit.");
        if (kits.stripTrailingZeros().scale() > 0) throw new IllegalArgumentException("Kits are built in whole numbers.");
        if (kits.compareTo(BigDecimal.valueOf(MAX_KITS)) > 0) throw new IllegalArgumentException("At most " + MAX_KITS + " kits in one build.");
    }

    /** What the build needs of each component. */
    public static Map<UUID, BigDecimal> needed(List<RecipeLine> recipe, BigDecimal kits) {
        Map<UUID, BigDecimal> m = new HashMap<>();
        for (RecipeLine l : recipe) m.put(l.componentItemId(), l.qtyPerKit().multiply(kits));
        return m;
    }

    /** The picks cover every recipe component exactly, use no other item, and name no place twice. */
    public static void checkPicks(List<RecipeLine> recipe, BigDecimal kits, List<Pick> picks) {
        checkKits(kits);
        if (picks == null || picks.isEmpty()) throw new IllegalArgumentException("Choose the stock the components come from.");
        if (picks.size() > MAX_PICKS) throw new IllegalArgumentException("A build can have at most " + MAX_PICKS + " pick lines.");
        Map<UUID, BigDecimal> need = needed(recipe, kits);
        Map<UUID, BigDecimal> got = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (Pick p : picks) {
            if (p.componentItemId() == null || p.locationId() == null) throw new IllegalArgumentException("Every pick needs an item and a location.");
            if (!need.containsKey(p.componentItemId())) throw new IllegalArgumentException("A picked item is not part of this kit's recipe.");
            WhseTransferRules.checkQty(p.qty());
            if (!seen.add(p.componentItemId() + "|" + p.lotId() + "|" + p.locationId())) {
                throw new IllegalArgumentException("The same item, lot and location is picked twice. Combine them into one line.");
            }
            got.merge(p.componentItemId(), p.qty(), BigDecimal::add);
        }
        for (Map.Entry<UUID, BigDecimal> e : need.entrySet()) {
            BigDecimal have = got.getOrDefault(e.getKey(), BigDecimal.ZERO);
            int c = have.compareTo(e.getValue());
            if (c < 0) throw new IllegalArgumentException("A component is short: " + e.getValue().stripTrailingZeros().toPlainString() + " needed, "
                    + have.stripTrailingZeros().toPlainString() + " picked.");
            if (c > 0) throw new IllegalArgumentException("Too much of a component is picked: " + e.getValue().stripTrailingZeros().toPlainString() + " needed, "
                    + have.stripTrailingZeros().toPlainString() + " picked.");
        }
    }

    /** Everything in a build sits in one warehouse. */
    public static void checkOneWarehouse(Set<UUID> warehouseIds) {
        if (warehouseIds.size() != 1) throw new IllegalArgumentException("The components and the finished kits must all be in the same warehouse.");
    }
}
