package za.co.handyflow.platform.supplychain.application.internal;

import za.co.handyflow.platform.supplychain.domain.enums.PoStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.Set;

/** What a purchase order should have committed on its project right now. Pure, so it is tested without Spring. */
public final class PoCommitmentRules {

    /** From approval until the order is cancelled. A draft, a pending or a rejected order commits nothing. */
    private static final Set<PoStatus> COMMITTING = EnumSet.of(PoStatus.APPROVED, PoStatus.SENT, PoStatus.ACKNOWLEDGED,
            PoStatus.PARTIALLY_RECEIVED, PoStatus.FULLY_RECEIVED, PoStatus.INVOICED, PoStatus.CLOSED);

    private PoCommitmentRules() {}

    /**
     * The commitment, in base currency and ex VAT: the order's subtotal less what supplier invoices already handed to AP have taken
     * (that part is now an AP bill, which posts its own actual cost), never below zero.
     */
    public static BigDecimal desired(PoStatus status, BigDecimal subtotal, BigDecimal invoicedSubtotal, BigDecimal exchangeRate) {
        if (status == null || !COMMITTING.contains(status) || subtotal == null) return BigDecimal.ZERO.setScale(2);
        BigDecimal open = subtotal.subtract(invoicedSubtotal == null ? BigDecimal.ZERO : invoicedSubtotal).max(BigDecimal.ZERO);
        BigDecimal rate = exchangeRate == null || exchangeRate.signum() <= 0 ? BigDecimal.ONE : exchangeRate;
        return open.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /** What to post to bring the project from {@code current} to {@code desired}; zero means nothing to post. */
    public static BigDecimal delta(BigDecimal current, BigDecimal desired) {
        BigDecimal c = current == null ? BigDecimal.ZERO : current;
        return desired.subtract(c).setScale(2, RoundingMode.HALF_UP);
    }
}
