package za.co.handyflow.platform.pos.application.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 2D: what happens to returned goods. RESELLABLE goes back on the shelf (today's behaviour, and the default);
 * DAMAGED never becomes sellable stock again. Pure.
 */
final class PosDispositionRules {

    enum Disposition { RESELLABLE, DAMAGED }

    private PosDispositionRules() {}

    /** Empty means RESELLABLE, as before. Anything else must be one of the two. */
    static Disposition parse(String s) {
        if (s == null || s.isBlank()) return Disposition.RESELLABLE;
        try { return Disposition.valueOf(s.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("A returned item is either RESELLABLE or DAMAGED"); }
    }

    /** One returned line: the catalogue item (null for an open item) and what to do with it. */
    record Choice(UUID catalogueItemId, Disposition disposition) {}

    /**
     * An item must have one disposition across the whole refund: the stock record keeps one return per item per refund,
     * so half resellable and half damaged of the same item has to be two refunds. Open items (no catalogue entry) are free.
     */
    static String conflict(List<Choice> choices, java.util.function.Function<UUID, String> itemName) {
        Map<UUID, Disposition> seen = new HashMap<>();
        for (Choice c : choices) {
            if (c.catalogueItemId() == null) continue;
            Disposition before = seen.putIfAbsent(c.catalogueItemId(), c.disposition());
            if (before != null && before != c.disposition()) {
                return "'" + itemName.apply(c.catalogueItemId()) + "' cannot be both resellable and damaged in one refund. Refund them separately.";
            }
        }
        return null;
    }
}
