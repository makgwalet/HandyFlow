package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** POS-9c: which promotion a sale line gets. Pure. The best percentage wins; promotions never stack. */
final class PosPromotionRules {
    private PosPromotionRules() {}

    static final BigDecimal MAX_PCT = new BigDecimal("90");

    record Promo(UUID id, String name, BigDecimal pct, BigDecimal minQty, boolean allItems, Set<UUID> items, LocalDate from, LocalDate to) {}
    record Match(UUID promotionId, String name, BigDecimal pct) {}

    /** A sale made by a layby collection is already priced; it must not be priced again. */
    static boolean skipsPromotions(String clientTransactionId) {
        return clientTransactionId != null && clientTransactionId.startsWith("layby-");
    }

    static boolean runningOn(Promo p, LocalDate day) {
        return !day.isBefore(p.from()) && (p.to() == null || !day.isAfter(p.to()));
    }

    /** The promotion that takes most off this line today, or null. Only catalogue items are in promotions. */
    static Match best(List<Promo> promos, UUID catalogueItemId, BigDecimal qty, LocalDate today) {
        if (promos == null || catalogueItemId == null || qty == null || qty.signum() <= 0) return null;
        Match best = null;
        for (Promo p : promos) {
            if (!runningOn(p, today)) continue;
            if (!p.allItems() && (p.items() == null || !p.items().contains(catalogueItemId))) continue;
            if (qty.compareTo(p.minQty()) < 0) continue;
            if (best == null || p.pct().compareTo(best.pct()) > 0) best = new Match(p.id(), p.name(), p.pct());
        }
        return best;
    }

    /** The discount a line really gets: the cashier's own line discount or the promotion's, whichever is more. Never stacked. */
    static BigDecimal effectivePct(BigDecimal lineDiscountPct, Match m) {
        BigDecimal own = lineDiscountPct == null ? BigDecimal.ZERO : lineDiscountPct;
        if (m == null) return lineDiscountPct;
        return m.pct().compareTo(own) > 0 ? m.pct() : lineDiscountPct;
    }

    /** Null when the promotion may be saved. */
    static String problem(String name, BigDecimal pct, BigDecimal minQty, boolean allItems, int itemCount, LocalDate from, LocalDate to) {
        if (name == null || name.trim().isEmpty() || name.trim().length() > 100) return "Give the promotion a name of up to 100 characters";
        if (pct == null || pct.signum() <= 0 || pct.compareTo(MAX_PCT) > 0) return "The discount must be more than 0% and at most 90%";
        if (pct.scale() > 2) return "The discount can have at most two decimals";
        if (minQty == null || minQty.signum() <= 0) return "The smallest quantity must be more than zero";
        if (!allItems && itemCount == 0) return "Choose the items it applies to, or apply it to all items";
        if (!allItems && itemCount > 200) return "A promotion can have at most 200 items";
        if (from == null) return "Choose the day it starts";
        if (to != null && to.isBefore(from)) return "The end day is before the start day";
        return null;
    }
}
