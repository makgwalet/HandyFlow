package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.pos.dto.SplitPaymentLine;

import java.math.BigDecimal;
import java.util.List;

/**
 * Pure cash-up rules (no Spring, no database), POS audit F-05 and F-09.
 * ACCOUNT and VOUCHER sales are never attached to a session: nothing is paid at the till, and the session-close
 * journal debits cash, so attaching them would put money in the drawer that never arrived.
 */
final class PosCashUpRules {

    private PosCashUpRules() {}

    /** Methods paid at the till that join the open session when accurate cash-up is on. CASH is handled separately (required). */
    static boolean joinsSession(String paymentMethod) {
        return "CARD".equals(paymentMethod) || "EFT".equals(paymentMethod) || "SPLIT".equals(paymentMethod);
    }

    /** Cash taken in a split sale: the sum of its CASH legs. */
    static BigDecimal cashPortion(List<SplitPaymentLine> legs) {
        if (legs == null) return BigDecimal.ZERO;
        return legs.stream()
                .filter(l -> "CASH".equals(l.paymentMethod()) && l.amount() != null)
                .map(SplitPaymentLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static BigDecimal expectedCash(BigDecimal cashSales, BigDecimal splitCash, BigDecimal cashRefunds) {
        return nz(cashSales).add(nz(splitCash)).subtract(nz(cashRefunds));
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
