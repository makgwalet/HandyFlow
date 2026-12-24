package za.co.handyflow.platform.clinic.application.internal;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Rules for handing money back to a patient (patch 1000, CLINIC-DEC-005). Pure, so it is tested without Spring. */
final class PatientRefundRules {

    private PatientRefundRules() {}

    /** What can still be handed back from a payment. Never below zero. */
    static BigDecimal refundable(BigDecimal paid, BigDecimal alreadyRefunded) {
        BigDecimal p = paid == null ? BigDecimal.ZERO : paid;
        BigDecimal r = alreadyRefunded == null ? BigDecimal.ZERO : alreadyRefunded;
        return p.subtract(r).max(BigDecimal.ZERO);
    }

    /** The amount to hand back, in rands and cents, or an IllegalArgumentException in plain words. */
    static BigDecimal checkAmount(BigDecimal amount, BigDecimal refundable) {
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Give the amount to hand back, more than zero.");
        if (amount.scale() > 2 && amount.stripTrailingZeros().scale() > 2) throw new IllegalArgumentException("An amount has at most two decimal places.");
        BigDecimal a = amount.setScale(2, java.math.RoundingMode.UNNECESSARY);
        if (a.compareTo(refundable) > 0)
            throw new IllegalArgumentException(refundable.signum() == 0
                    ? "Everything paid on this payment has already been handed back."
                    : "At most " + refundable.setScale(2, java.math.RoundingMode.UNNECESSARY).toPlainString() + " can still be handed back from this payment.");
        return a;
    }

    /** Why this cannot be posted, or null. */
    static String blocker(UUID arId, UUID bankGl) {
        if (arId == null) return "The chart of accounts has no Accounts Receivable account (" + MoneyPostingRules.AR_CODE + ").";
        if (bankGl == null) return "The bank account the money left must be linked to a ledger account.";
        return null;
    }

    /** Money out: the receivable goes back up, the bank goes down. Call only when {@link #blocker} is null. */
    static List<MoneyPostingRules.Line> lines(BigDecimal amount, UUID arId, UUID bankGl) {
        return List.of(new MoneyPostingRules.Line(arId, amount, null), new MoneyPostingRules.Line(bankGl, null, amount));
    }

    /** The journal's memo: names the payment, never the patient. */
    static String description(UUID paymentId) { return "Patient refund on payment " + paymentId; }
}
