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

    static final java.util.Set<String> REASON_CODES =
            java.util.Set.of("FAULTY", "WRONG_ITEM", "CHANGED_MIND", "PRICE_ERROR", "DUPLICATE_SALE", "OTHER");

    /** Ways a refund can be given. STORE_CREDIT is an exchange or a card-paid sale given back as credit; the rest are how a sale can be paid. */
    static final java.util.Set<String> REFUND_METHODS =
            java.util.Set.of("CASH", "CARD", "EFT", "ACCOUNT", "SPLIT", "VOUCHER", "STORE_CREDIT");

    private PosRefundRules() {}

    /** Null means "the way the sale was paid". */
    static Optional<String> methodProblem(String method) {
        return method == null || REFUND_METHODS.contains(method) ? Optional.empty()
                : Optional.of("Refund method must be one of " + String.join(", ", new java.util.TreeSet<>(REFUND_METHODS)));
    }

    /** One line of a refund request: which sale line, and how many come back. */
    record Line(UUID itemId, BigDecimal qty) {}

    /**
     * Checks the refund lines on their own, before they are compared with what was sold: at least one line, every quantity above zero,
     * and no sale line named twice (two lines for the same item would each pass a check against what is already saved, and pay twice).
     */
    static Optional<String> linesProblem(List<Line> lines) {
        if (lines == null || lines.isEmpty()) return Optional.of("Choose at least one item to refund");
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (Line l : lines) {
            if (l == null || l.itemId() == null) return Optional.of("A refund line has no item");
            if (l.qty() == null || l.qty().signum() <= 0) return Optional.of("The quantity to refund must be more than zero");
            if (!seen.add(l.itemId())) return Optional.of("The same item is on the refund twice. Put the whole quantity on one line.");
        }
        return Optional.empty();
    }

    /** Null code is fine (the free-text reason is still required). */
    static Optional<String> reasonCodeProblem(String code) {
        return code == null || REASON_CODES.contains(code) ? Optional.empty()
                : Optional.of("Refund reason code must be one of " + String.join(", ", new java.util.TreeSet<>(REASON_CODES)));
    }

    /** limit null = no limit. */
    static Optional<String> refundLimitProblem(BigDecimal refundTotal, BigDecimal limit) {
        if (limit == null || refundTotal.compareTo(limit) <= 0) return Optional.empty();
        return Optional.of("A refund above " + limit.setScale(2, RoundingMode.HALF_UP).toPlainString()
                + " needs a manager. This refund is " + refundTotal.setScale(2, RoundingMode.HALF_UP).toPlainString());
    }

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
