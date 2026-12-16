package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Everything the sale, refund and void paths need from stock (POS audit F-04, design in
 * POS_STOCK_FACADE_DESIGN.md). Today there is one implementation, {@link LegacyPosStock}, which keeps the
 * existing {@code pos_stock_*} tables. A later patch adds a Supply Chain implementation behind a per-tenant
 * setting. Implementations run inside the caller's transaction.
 */
interface PosStockPort {

    /** One requested stock line. A null catalogue item (open item) is never stock-tracked. */
    record Line(UUID catalogueItemId, BigDecimal qty) {}

    /** What {@link #checkSale} decided; opaque to the caller, handed back to {@link #issueSale}. */
    interface SalePlan {}

    /**
     * Checks that every tracked line can be sold. Writes nothing.
     *
     * @throws za.co.handyflow.platform.shared.BusinessException when a tracked item is short
     */
    SalePlan checkSale(TenantId tenantId, List<Line> lines, Function<UUID, String> itemName);

    /** Takes the planned quantities out and records the movements. */
    void issueSale(TenantId tenantId, SalePlan plan, UUID transactionId, String transactionNumber, UUID userId);

    /** Puts a refunded quantity back. Does nothing when the item is not stock-tracked. */
    void returnForRefund(TenantId tenantId, UUID catalogueItemId, BigDecimal qty,
                         UUID refundId, String refundNumber, String originalNumber, UUID userId);

    /** Puts a voided quantity back. Does nothing when the item is not stock-tracked. */
    void returnForVoid(TenantId tenantId, UUID catalogueItemId, BigDecimal qty,
                       UUID transactionId, String transactionNumber, String reason, UUID userId);
}
