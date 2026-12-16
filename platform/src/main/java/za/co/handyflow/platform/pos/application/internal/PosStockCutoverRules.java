package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.pos.dto.StockCutoverReport.Finding;
import za.co.handyflow.platform.pos.dto.StockCutoverReport.Row;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Pure rules (no Spring, no database) for moving a tenant's POS stock into Supply Chain. */
final class PosStockCutoverRules {

    static final String OPEN_CASH_SESSION     = "OPEN_CASH_SESSION";
    static final String OPEN_ADJUSTMENTS      = "OPEN_ADJUSTMENTS";
    static final String OPEN_PURCHASE_ORDERS  = "OPEN_PURCHASE_ORDERS";
    static final String NEGATIVE_BALANCE      = "NEGATIVE_BALANCE";
    static final String NOT_IN_CATALOGUE      = "NOT_IN_CATALOGUE";
    static final String NON_STOCK_WITH_BALANCE = "NON_STOCK_WITH_BALANCE";
    static final String RECONCILE_DIFFERENCE  = "RECONCILE_DIFFERENCE";

    /** Findings that make copying balances pointless until a person fixes the item; the rest only block the switch. */
    static final java.util.Set<String> ITEM_LEVEL = java.util.Set.of(NEGATIVE_BALANCE, NOT_IN_CATALOGUE, NON_STOCK_WITH_BALANCE);

    private PosStockCutoverRules() {}

    /**
     * @param tracked     POS tracks stock for it (untracked items are ignored entirely)
     * @param inCatalogue the catalogue still has the item
     * @param scQty       quantity on hand in Supply Chain, or null when it has no record there
     */
    record Item(UUID catalogueItemId, String name, boolean tracked, BigDecimal posQty,
                boolean inCatalogue, String itemType, BigDecimal scQty) {

        /** Tracked, known to the catalogue, and a stock type: its balance can be moved. */
        boolean migratable() { return tracked && inCatalogue && PosStockTypes.isStock(itemType); }

        /** POS minus Supply Chain, but only for items that have a POS balance to move; zero otherwise. */
        BigDecimal difference() {
            if (!migratable() || posQty.signum() <= 0) return BigDecimal.ZERO;
            return posQty.subtract(scQty == null ? BigDecimal.ZERO : scQty);
        }
    }

    static List<Row> rows(List<Item> items) {
        List<Row> out = new ArrayList<>();
        for (Item i : items) {
            if (!i.migratable()) continue;
            if (i.posQty().signum() == 0 && (i.scQty() == null || i.scQty().signum() == 0)) continue;
            out.add(new Row(i.catalogueItemId(), i.name(), i.posQty(), i.scQty(), i.difference()));
        }
        return out;
    }

    static List<Finding> findings(List<Item> items, int openAdjustments, int openPurchaseOrders, boolean openCashSession) {
        List<Finding> out = new ArrayList<>();
        if (openCashSession) out.add(new Finding(OPEN_CASH_SESSION, true,
                "A cash session is open. Close it first; switch while the shop is closed.", 1));
        if (openAdjustments > 0) out.add(new Finding(OPEN_ADJUSTMENTS, true,
                openAdjustments + " stock adjustment(s) are still drafts. Apply or discard them in POS first.", openAdjustments));
        if (openPurchaseOrders > 0) out.add(new Finding(OPEN_PURCHASE_ORDERS, true,
                openPurchaseOrders + " POS purchase order(s) are still open. Receive or cancel them in POS first.", openPurchaseOrders));

        int negative = 0, missing = 0, nonStock = 0, differences = 0;
        for (Item i : items) {
            if (!i.tracked()) continue;
            if (i.posQty().signum() < 0) negative++;
            if (!i.inCatalogue()) { if (i.posQty().signum() != 0) missing++; continue; }
            if (!PosStockTypes.isStock(i.itemType()) && i.posQty().signum() != 0) nonStock++;
            if (i.difference().signum() != 0) differences++;
        }
        if (negative > 0) out.add(new Finding(NEGATIVE_BALANCE, true,
                negative + " item(s) have a negative POS balance. Correct them with a stock adjustment first.", negative));
        if (missing > 0) out.add(new Finding(NOT_IN_CATALOGUE, true,
                missing + " item(s) with stock are no longer in the catalogue and cannot be moved.", missing));
        if (nonStock > 0) out.add(new Finding(NON_STOCK_WITH_BALANCE, true,
                nonStock + " item(s) with stock are of a type that is not stock (service, labour and so on). "
                        + "Adjust them to zero or change the item type.", nonStock));
        if (differences > 0) out.add(new Finding(RECONCILE_DIFFERENCE, true,
                differences + " item(s) do not match between POS and Supply Chain. Copy the balances, or resolve the differences listed.",
                differences));
        return out;
    }

    static boolean ready(List<Finding> findings) {
        return findings.stream().noneMatch(Finding::blocking);
    }

    static boolean blocksCopy(List<Finding> findings) {
        return findings.stream().anyMatch(f -> f.blocking() && ITEM_LEVEL.contains(f.code()));
    }
}
