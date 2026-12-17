package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.InsufficientStockException;
import za.co.handyflow.platform.supplychain.application.StockFacade;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Stock from Supply Chain, for a tenant that has been switched (setting {@code stock_source} = SUPPLYCHAIN).
 * Same contract as {@link LegacyPosStock}; the quantities live in Supply Chain's inventory.
 * <p>
 * Which items count as stock (design point S-2): catalogue items of type PRODUCT or CONSUMABLE, and items with no
 * type (the catalogue's own default is PRODUCT). Services, labour, subscriptions, packages, rentals and "other"
 * are never stock. Items the catalogue does not know are not stock either, as before. A product that has no
 * stock record is treated as having none on hand, so it cannot be sold while negative stock is refused.
 */
final class SupplyChainStock implements PosStockPort {

    private final StockFacade stock;
    private final CatalogueFacade catalogue;
    private final Predicate<TenantId> allowNegative;

    SupplyChainStock(StockFacade stock, CatalogueFacade catalogue, Predicate<TenantId> allowNegative) {
        this.stock = stock;
        this.catalogue = catalogue;
        this.allowNegative = allowNegative;
    }

    private record Plan(UUID location, List<StockFacade.Line> lines, boolean allowNegative,
                        Function<UUID, String> itemName) implements SalePlan {}

    @Override
    public Map<UUID, BigDecimal> unitCosts(TenantId tenantId, java.util.Collection<UUID> catalogueItemIds) {
        Map<UUID, BigDecimal> out = new LinkedHashMap<>();
        UUID location = stock.existingStoreLocation(tenantId).orElse(null);
        if (location == null) return out;
        for (UUID id : catalogueItemIds) {
            if (id == null || !isStock(tenantId, id)) continue;
            stock.stockOf(tenantId, location, id).map(StockFacade.StockRow::avgCost).map(PosMarginRules::usableCost)
                    .ifPresent(c -> out.put(id, c));
        }
        return out;
    }

    @Override
    public SalePlan checkSale(TenantId tenantId, List<Line> lines, Function<UUID, String> itemName) {
        return checkSale(tenantId, lines, itemName, null);
    }

    @Override
    public SalePlan checkSale(TenantId tenantId, List<Line> lines, Function<UUID, String> itemName, List<String> shortages) {
        List<StockFacade.Line> tracked = tracked(tenantId, lines);
        boolean allowNeg = allowNegative.test(tenantId);
        if (tracked.isEmpty()) return new Plan(null, tracked, allowNeg, itemName);

        UUID location = stock.storeLocation(tenantId);
        if (!allowNeg) {
            Map<UUID, BigDecimal> wanted = new LinkedHashMap<>();
            for (StockFacade.Line l : tracked) wanted.merge(l.catalogueItemId(), l.qty(), BigDecimal::add);
            Map<UUID, StockFacade.Availability> have = stock.availability(tenantId, location, wanted.keySet());
            for (Map.Entry<UUID, BigDecimal> w : wanted.entrySet()) {
                StockFacade.Availability a = have.get(w.getKey());
                BigDecimal onHand = a == null ? BigDecimal.ZERO : a.onHand();
                if (onHand.compareTo(w.getValue()) < 0) {
                    BusinessException short_ = shortage(itemName.apply(w.getKey()), onHand, w.getValue());
                    if (shortages == null) throw short_;
                    shortages.add(short_.getMessage());
                }
            }
        }
        // a sale that is short and was asked to be recorded anyway is issued allowing the balance to go below zero
        return new Plan(location, tracked, allowNeg || (shortages != null && !shortages.isEmpty()), itemName);
    }

    @Override
    public void issueSale(TenantId tenantId, SalePlan plan, UUID transactionId, String transactionNumber, UUID userId) {
        Plan p = (Plan) plan;
        if (p.lines().isEmpty()) return;
        try {
            stock.issueForSale(tenantId, p.location(), transactionId, transactionNumber,
                    p.lines(), p.allowNegative(), userId, null);
        } catch (InsufficientStockException e) {
            // Someone else sold the last of it between the check and the write; the whole sale rolls back.
            StockFacade.Shortage s = e.getShortages().get(0);
            throw shortage(p.itemName().apply(s.catalogueItemId()), s.available(), s.requested());
        }
    }

    @Override
    public void returnForRefund(TenantId tenantId, List<Line> lines, UUID originalTransactionId,
                                UUID refundId, String refundNumber, String originalNumber, UUID userId) {
        List<StockFacade.Line> tracked = tracked(tenantId, lines);
        if (tracked.isEmpty()) return;
        stock.returnToStock(tenantId, stock.storeLocation(tenantId), StockFacade.ReturnKind.REFUND, refundId,
                refundNumber, originalTransactionId, tracked, StockFacade.Disposition.RESELLABLE, userId, null);
    }

    @Override
    public void returnForRefund(TenantId tenantId, List<Line> resellable, List<Line> damaged, UUID originalTransactionId,
                                UUID refundId, String refundNumber, String originalNumber, UUID userId) {
        returnForRefund(tenantId, resellable, originalTransactionId, refundId, refundNumber, originalNumber, userId);
        List<StockFacade.Line> bad = tracked(tenantId, damaged);
        if (bad.isEmpty()) return;
        // Received and written off in one step, so Supply Chain keeps the trail but the item is not sellable again.
        stock.returnToStock(tenantId, stock.storeLocation(tenantId), StockFacade.ReturnKind.REFUND, refundId,
                refundNumber, originalTransactionId, bad, StockFacade.Disposition.DAMAGED, userId, null);
    }

    @Override
    public void returnForVoid(TenantId tenantId, List<Line> lines,
                              UUID transactionId, String transactionNumber, String reason, UUID userId) {
        List<StockFacade.Line> tracked = tracked(tenantId, lines);
        if (tracked.isEmpty()) return;
        stock.returnToStock(tenantId, stock.storeLocation(tenantId), StockFacade.ReturnKind.VOID, transactionId,
                transactionNumber, transactionId, tracked, StockFacade.Disposition.RESELLABLE, userId, null);
    }

    /** Lines that are real stock items with a quantity above zero. */
    private List<StockFacade.Line> tracked(TenantId tenantId, List<Line> lines) {
        List<StockFacade.Line> out = new ArrayList<>();
        for (Line l : lines) {
            if (l.catalogueItemId() == null || l.qty() == null || l.qty().signum() <= 0) continue;
            if (isStock(tenantId, l.catalogueItemId())) out.add(new StockFacade.Line(l.catalogueItemId(), l.qty()));
        }
        return out;
    }

    private boolean isStock(TenantId tenantId, UUID catalogueItemId) {
        return catalogue.findItemById(tenantId, catalogueItemId)
                .map(c -> PosStockTypes.isStock(c.itemType()))
                .orElse(false);
    }

    private static BusinessException shortage(String name, BigDecimal available, BigDecimal requested) {
        return new BusinessException("Insufficient stock for '" + name
                + "'. Available: " + available.stripTrailingZeros().toPlainString()
                + ", requested: " + requested.stripTrailingZeros().toPlainString());
    }
}
