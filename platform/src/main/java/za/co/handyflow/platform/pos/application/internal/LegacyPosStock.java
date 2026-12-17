package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.pos.domain.model.PosStockItem;
import za.co.handyflow.platform.pos.domain.model.PosStockMovement;
import za.co.handyflow.platform.pos.domain.repository.PosStockItemRepository;
import za.co.handyflow.platform.pos.domain.repository.PosStockMovementRepository;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.BusinessException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Today's behaviour, moved out of {@code PosService} unchanged: stock kept in POS's own
 * {@code pos_stock_items} and {@code pos_stock_movements}. Same checks, same movement types and wording,
 * same low-stock edge trigger.
 */
final class LegacyPosStock implements PosStockPort {

    /** Called when a sale takes an item from "not low" into "low". */
    @FunctionalInterface
    interface LowStockListener {
        void onLow(TenantId tenantId, PosStockItem item);
    }

    private final PosStockItemRepository     stockItemRepo;
    private final PosStockMovementRepository movementRepo;
    private final LowStockListener           lowStock;

    LegacyPosStock(PosStockItemRepository stockItemRepo, PosStockMovementRepository movementRepo,
                   LowStockListener lowStock) {
        this.stockItemRepo = stockItemRepo;
        this.movementRepo  = movementRepo;
        this.lowStock      = lowStock;
    }

    private record Deduction(PosStockItem stockItem, BigDecimal qty) {}

    private record Plan(List<Deduction> deductions) implements SalePlan {}

    @Override
    public java.util.Map<UUID, BigDecimal> unitCosts(TenantId tenantId, java.util.Collection<UUID> catalogueItemIds) {
        java.util.Map<UUID, BigDecimal> out = new java.util.HashMap<>();
        for (UUID id : catalogueItemIds) {
            if (id == null) continue;
            stockItemRepo.findByTenantIdAndCatalogueItemId(tenantId, id)
                    .filter(PosStockItem::isTrackStock)
                    .map(PosStockItem::getCostPrice)
                    .map(PosMarginRules::usableCost)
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
        List<Deduction> deductions = new ArrayList<>();
        for (Line line : lines) {
            if (line.catalogueItemId() == null) continue; // custom open item, no stock tracking
            PosStockItem stockItem = stockItemRepo
                    .findByTenantIdAndCatalogueItemId(tenantId, line.catalogueItemId())
                    .orElse(null);
            if (stockItem != null && stockItem.isTrackStock()) {
                BigDecimal available = stockItem.getAvailableQty();
                if (available.compareTo(line.qty()) < 0) {
                    BusinessException short_ = new BusinessException(
                            "Insufficient stock for '" + itemName.apply(line.catalogueItemId())
                                    + "'. Available: " + available.stripTrailingZeros().toPlainString()
                                    + ", requested: " + line.qty().stripTrailingZeros().toPlainString());
                    if (shortages == null) throw short_;
                    shortages.add(short_.getMessage());
                }
                deductions.add(new Deduction(stockItem, line.qty()));
            }
        }
        return new Plan(deductions);
    }

    @Override
    public void issueSale(TenantId tenantId, SalePlan plan, UUID transactionId, String transactionNumber, UUID userId) {
        for (Deduction d : ((Plan) plan).deductions()) {
            BigDecimal qtyBefore = d.stockItem().getQtyOnHand();
            boolean wasLow = d.stockItem().isLowStock();
            d.stockItem().adjustQty(d.qty().negate());
            stockItemRepo.save(d.stockItem());

            movementRepo.save(PosStockMovement.create(
                    tenantId.getValue(), d.stockItem().getId(),
                    "SALE", d.qty().negate(),
                    qtyBefore, d.stockItem().getQtyOnHand(),
                    "SALE", transactionId,
                    "POS Sale " + transactionNumber, userId));

            // Edge-triggered: only the sale that crosses the item from "not low" into "low".
            if (!wasLow && d.stockItem().isLowStock()) {
                lowStock.onLow(tenantId, d.stockItem());
            }
        }
    }

    @Override
    public void returnForRefund(TenantId tenantId, List<Line> lines, UUID originalTransactionId,
                                UUID refundId, String refundNumber, String originalNumber, UUID userId) {
        for (Line line : lines) {
            if (line.catalogueItemId() == null) continue;
            returnOne(tenantId, line.catalogueItemId(), line.qty(), "REFUND", refundId,
                    "Refund " + refundNumber + " against " + originalNumber, userId);
        }
    }

    @Override
    public void returnForVoid(TenantId tenantId, List<Line> lines,
                              UUID transactionId, String transactionNumber, String reason, UUID userId) {
        for (Line line : lines) {
            if (line.catalogueItemId() == null) continue;
            returnOne(tenantId, line.catalogueItemId(), line.qty(), "VOID", transactionId,
                    "Void of " + transactionNumber + ": " + reason, userId);
        }
    }

    private void returnOne(TenantId tenantId, UUID catalogueItemId, BigDecimal qty,
                           String referenceType, UUID referenceId, String notes, UUID userId) {
        stockItemRepo.findByTenantIdAndCatalogueItemId(tenantId, catalogueItemId).ifPresent(stockItem -> {
            BigDecimal qtyBefore = stockItem.getQtyOnHand();
            stockItem.adjustQty(qty);
            stockItemRepo.save(stockItem);
            movementRepo.save(PosStockMovement.create(
                    tenantId.getValue(), stockItem.getId(),
                    "RETURN", qty,
                    qtyBefore, stockItem.getQtyOnHand(),
                    referenceType, referenceId,
                    notes, userId));
        });
    }
}
