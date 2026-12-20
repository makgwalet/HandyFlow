package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;

/**
 * POS-6 (Q4): splits the shift's debit between the cash clearing account and, when the business gave account codes for them,
 * a card account and an EFT account. Pure. Without codes nothing changes: everything stays on the cash account.
 */
final class PosTenderRules {
    private PosTenderRules() {}

    /** All three amounts are positive or zero and add up to the plan's total. */
    record Split(BigDecimal cash, BigDecimal card, BigDecimal eft) {}

    /**
     * @param planTotal  the journal's total (positive)
     * @param reversed   the journal goes the other way (refunds beat sales)
     * @param netCard    card sales minus card refunds for the shift (signed)
     * @param netEft     EFT sales minus EFT refunds (signed)
     * @param cardCoded  the business gave a card account code
     * @param eftCoded   the business gave an EFT account code
     * A tender whose net points the wrong way, or is zero, stays in cash. Nothing can exceed the total, so the cash part is never negative.
     */
    static Split split(BigDecimal planTotal, boolean reversed, BigDecimal netCard, BigDecimal netEft, boolean cardCoded, boolean eftCoded) {
        BigDecimal total = planTotal == null ? BigDecimal.ZERO : planTotal;
        BigDecimal card = cardCoded ? inDirection(netCard, reversed) : BigDecimal.ZERO;
        card = card.min(total);
        BigDecimal eft = eftCoded ? inDirection(netEft, reversed) : BigDecimal.ZERO;
        eft = eft.min(total.subtract(card));
        return new Split(total.subtract(card).subtract(eft), card, eft);
    }

    private static BigDecimal inDirection(BigDecimal signed, boolean reversed) {
        if (signed == null) return BigDecimal.ZERO;
        BigDecimal v = reversed ? signed.negate() : signed;
        return v.signum() > 0 ? v : BigDecimal.ZERO;
    }

    static boolean anyCode(String card, String eft) {
        return (card != null && !card.isBlank()) || (eft != null && !eft.isBlank());
    }
}
