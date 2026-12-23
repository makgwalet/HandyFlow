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

    // ── un-kitting ────────────────────────────────────────────────────────

    public record Return(UUID componentItemId, UUID lotId, UUID locationId) {}

    /** Whole kits, at least one, and not more than are still built (built less what was already taken apart). */
    public static void checkUnkits(BigDecimal kits, BigDecimal built, BigDecimal alreadyUnbuilt) {
        checkKits(kits);
        BigDecimal left = built.subtract(alreadyUnbuilt);
        if (kits.compareTo(left) > 0) throw new IllegalArgumentException("Only " + left.stripTrailingZeros().toPlainString() + " kit(s) from this build can still be taken apart.");
    }

    /** What comes back of one component and lot: what the build used, in proportion to the kits taken apart. It must divide exactly (three decimals). */
    public static BigDecimal share(BigDecimal used, BigDecimal built, BigDecimal kits) {
        BigDecimal r = used.multiply(kits).divide(built, 3, java.math.RoundingMode.HALF_UP);
        if (r.multiply(built).compareTo(used.multiply(kits)) != 0) {
            throw new IllegalArgumentException("These kits cannot be taken apart in this number: the components would not divide evenly. Take apart all that is left, or another number.");
        }
        if (r.signum() <= 0) throw new IllegalArgumentException("Nothing would come back for a component. Choose a larger number of kits.");
        return r;
    }

    /** Every component-and-lot group the build used has exactly one place to return to, and nothing else is named. */
    public static void checkReturns(Set<String> groups, List<Return> returns) {
        if (returns == null || returns.isEmpty()) throw new IllegalArgumentException("Choose where each component goes back.");
        Set<String> seen = new HashSet<>();
        for (Return r : returns) {
            if (r.componentItemId() == null || r.locationId() == null) throw new IllegalArgumentException("Every return needs an item and a location.");
            String key = groupKey(r.componentItemId(), r.lotId());
            if (!groups.contains(key)) throw new IllegalArgumentException("A return names a component or lot that this build did not use.");
            if (!seen.add(key)) throw new IllegalArgumentException("The same component and lot has two places to go back to. Choose one.");
        }
        if (seen.size() != groups.size()) throw new IllegalArgumentException("Choose where every component goes back.");
    }

    public static String groupKey(UUID componentItemId, UUID lotId) { return componentItemId + "|" + lotId; }

    public static String unNumberFor(long next) { return "UKT" + String.format("%05d", next); }
}
