package za.co.handyflow.platform.pos.dto;

import jakarta.validation.constraints.NotEmpty;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Request body for POST /pos/sell.
 *
 * Payment routing:
 *  - Single payment: set paymentMethod + amountTendered (for CASH).
 *  - Split payment:  set paymentMethod = "SPLIT" and populate splitPayments list.
 *    The sum of splitPayments[].amount must equal the computed totalAmount.
 */
public record ProcessSaleRequest(
        UUID             customerId,
        String           customerName,
        @NotEmpty List<SaleLineItem> items,

        // Single payment
        String           paymentMethod,     // CASH|CARD|EFT|ACCOUNT|SPLIT|VOUCHER
        BigDecimal       amountTendered,    // only for CASH single payment
        String           paymentRef,        // EFT ref / card auth code

        // Split payment — populated only when paymentMethod = SPLIT
        List<SplitPaymentLine> splitPayments,

        // Optional discount at transaction level (e.g. loyalty discount)
        BigDecimal       transactionDiscountPct,    // applied after line discounts

        // Session link — populated automatically by service; clients need not set this
        UUID             cashSessionId,

        String           notes,

        // O1: the till's own id for this sale (a UUID is right). Sent twice, the second send returns the first sale and makes nothing new. Optional.
        String           clientTransactionId
) {
    /** Every caller written before O1 keeps working: no client id. */
    public ProcessSaleRequest(UUID customerId, String customerName, List<SaleLineItem> items, String paymentMethod, BigDecimal amountTendered,
                              String paymentRef, List<SplitPaymentLine> splitPayments, BigDecimal transactionDiscountPct, UUID cashSessionId, String notes) {
        this(customerId, customerName, items, paymentMethod, amountTendered, paymentRef, splitPayments, transactionDiscountPct, cashSessionId, notes, null);
    }

    public record SaleLineItem(
            UUID       catalogueItemId,
            String     itemName,           // fallback if no catalogueItemId (custom/open item)
            BigDecimal qty,
            BigDecimal unitPrice,          // override catalogue price if set
            BigDecimal discountPct,        // line-level discount
            String     taxClass            // custom items only: STANDARD, ZERO_RATED or EXEMPT; empty means standard (as before)
    ) {
        /** Without a tax class: standard, exactly as before. */
        public SaleLineItem(UUID catalogueItemId, String itemName, BigDecimal qty, BigDecimal unitPrice, BigDecimal discountPct) {
            this(catalogueItemId, itemName, qty, unitPrice, discountPct, null);
        }
    }
}
