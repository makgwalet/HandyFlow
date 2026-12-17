package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * S1 (decision S-2): which catalogue items that POS sold have no item type. POS counts a typeless item as stock, as the
 * catalogue's own default is PRODUCT, but a typeless service item would then wrongly take stock. Pure rules, no database.
 */
final class PosUntypedItemsRules {
    private PosUntypedItemsRules() {}

    /** Most distinct items looked up in one report. */
    static final int MAX_ITEMS = 500;

    /** What POS sold of one catalogue item in the period. */
    record Sold(UUID itemId, BigDecimal qty, Instant lastSold) {}

    /** What the catalogue says about it. A null catalogue item means it can no longer be found. */
    record Known(UUID itemId, String name, String sku, String itemType) {}

    enum Kind { NO_TYPE, NOT_FOUND }

    record Line(UUID itemId, String name, String sku, Kind kind, BigDecimal qtySold, Instant lastSold) {}

    /** True when the catalogue holds no type for the item. */
    static boolean untyped(String itemType) { return itemType == null || itemType.isBlank(); }

    /**
     * The lines to correct: items with no type, and items POS sold that the catalogue no longer returns (those cannot be
     * judged, and are listed so nobody assumes they were checked). Most sold first, then name.
     */
    static List<Line> build(List<Sold> sold, java.util.Map<UUID, Known> catalogue) {
        List<Line> out = new ArrayList<>();
        for (Sold s : sold) {
            Known k = catalogue.get(s.itemId());
            if (k == null) out.add(new Line(s.itemId(), null, null, Kind.NOT_FOUND, s.qty(), s.lastSold()));
            else if (untyped(k.itemType())) out.add(new Line(s.itemId(), k.name(), k.sku(), Kind.NO_TYPE, s.qty(), s.lastSold()));
        }
        out.sort(Comparator.comparing((Line l) -> l.qtySold() == null ? BigDecimal.ZERO : l.qtySold()).reversed()
                .thenComparing(l -> l.name() == null ? "" : l.name().toLowerCase()));
        return out;
    }
}
