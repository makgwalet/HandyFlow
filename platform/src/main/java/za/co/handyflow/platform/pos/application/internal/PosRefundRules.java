package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure sale-discount, refund and void rules (no Spring, no database), POS audit F-07, F-08 and F-23.
 */
final class PosRefundRules {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private PosRefundRules() {}

    record Priced(BigDecimal vat, BigDecimal total) {}

    /** Shares a sale discount across lines in proportion to their net value; the last line takes the rounding rest. */
    static List<BigDecimal> allocate(List<BigDecimal> nets, BigDecimal discount) {
        BigDecimal sum = nets.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BigDecimal> shares = new ArrayList<>();
        BigDecimal used = BigDecimal.ZERO;
        for (int i = 0; i < nets.size(); i++) {
            BigDecimal share;
            if (i == nets.size() - 1 || sum.signum() == 0) {
                share = i == nets.size() - 1 ? discount.subtract(used) : BigDecimal.ZERO;
            } else {
                share = discount.multiply(nets.get(i)).divide(sum, 2, RoundingMode.HALF_UP);
            }
            shares.add(share);
            used = used.add(share);
        }
        return shares;
    }

    /** VAT is taken on each line's net after its share of the sale discount. */
    static Priced priceWithSaleDiscount(List<BigDecimal> nets, List<BigDecimal> vatRatesPct, BigDecimal discount) {
        List<BigDecimal> shares = allocate(nets, discount);
        BigDecimal vat = BigDecimal.ZERO, total = BigDecimal.ZERO;
        for (int i = 0; i < nets.size(); i++) {
            BigDecimal after = nets.get(i).subtract(shares.get(i)).max(BigDecimal.ZERO);
            BigDecimal lineVat = after.multiply(vatRatesPct.get(i)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            vat = vat.add(lineVat);
            total = total.add(after).add(lineVat);
        }
        return new Priced(vat, total);
    }

    /** raw x paid / linesSum, to cents. */
    static BigDecimal scale(BigDecimal raw, BigDecimal paid, BigDecimal linesSum) {
        return raw.multiply(paid).divide(linesSum, 2, RoundingMode.HALF_UP);
    }

    /** Quantity a void puts back: what was sold less what a refund already returned, never below zero. */
    static BigDecimal qtyToRestore(BigDecimal sold, BigDecimal alreadyRefunded) {
        return sold.subtract(alreadyRefunded).max(BigDecimal.ZERO);
    }

    static Optional<String> voidRefusal(boolean isRefundRow, boolean isFullyRefunded) {
        if (isRefundRow) return Optional.of("A refund cannot be voided");
        if (isFullyRefunded) return Optional.of("A fully refunded sale cannot be voided");
        return Optional.empty();
    }

    /**
     * Does a refund line return the given sale line? Linked lines match by id. Unlinked (older) lines match by catalogue
     * item, as before; a custom item has no catalogue item, so an unlinked line for it matches nothing.
     */
    static boolean refundLineMatches(UUID linkedOriginalItemId, UUID refundCatalogueId, UUID saleItemId, UUID saleCatalogueId) {
        if (linkedOriginalItemId != null) return linkedOriginalItemId.equals(saleItemId);
        return refundCatalogueId != null && refundCatalogueId.equals(saleCatalogueId);
    }
}
