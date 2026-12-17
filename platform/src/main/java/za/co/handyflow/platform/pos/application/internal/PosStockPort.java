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

    /**
     * O7, for a sale that has already happened (an offline sale): like {@link #checkSale(TenantId, List, Function)}, but when {@code shortages}
     * is not null a short item is written there (one message per item, same wording as the refusal) and the check passes, so the sale can still
     * be recorded and stock goes below zero. A null list behaves exactly as the three-argument method. An implementation that cannot do this refuses.
     */
    default SalePlan checkSale(TenantId tenantId, List<Line> lines, Function<UUID, String> itemName, List<String> shortages) {
        if (shortages == null) return checkSale(tenantId, lines, itemName);
        throw new za.co.handyflow.platform.shared.BusinessException("This stock set-up cannot record a sale that is short of stock.");
    }

    /** Takes the planned quantities out and records the movements. */
    void issueSale(TenantId tenantId, SalePlan plan, UUID transactionId, String transactionNumber, UUID userId);

    /**
     * Puts refunded quantities back, all lines of one refund in one call (the Supply Chain implementation needs the
     * whole refund at once). Items that are not stock-tracked are ignored.
     */
    void returnForRefund(TenantId tenantId, List<Line> lines, UUID originalTransactionId,
                         UUID refundId, String refundNumber, String originalNumber, UUID userId);

    /**
     * What one unit of each stock-tracked item costs right now, for the margin report (phase 2E). Items that are not
     * tracked, or have no usable cost, are left out. Read only. The default knows no costs.
     */
    default java.util.Map<UUID, BigDecimal> unitCosts(TenantId tenantId, java.util.Collection<UUID> catalogueItemIds) {
        return java.util.Map.of();
    }

    /**
     * A refund in which some lines are damaged (phase 2D). Resellable lines go back as in the method above; damaged lines
     * never become sellable stock again. The default does nothing for damaged lines, which is right for POS's own stock:
     * the sale already took them out and nothing puts them back. Same one-call-per-refund rule.
     */
    default void returnForRefund(TenantId tenantId, List<Line> resellable, List<Line> damaged, UUID originalTransactionId,
                                 UUID refundId, String refundNumber, String originalNumber, UUID userId) {
        returnForRefund(tenantId, resellable, originalTransactionId, refundId, refundNumber, originalNumber, userId);
    }

    /** Puts voided quantities back, all lines of one void in one call. Items that are not stock-tracked are ignored. */
    void returnForVoid(TenantId tenantId, List<Line> lines,
                       UUID transactionId, String transactionNumber, String reason, UUID userId);
}
