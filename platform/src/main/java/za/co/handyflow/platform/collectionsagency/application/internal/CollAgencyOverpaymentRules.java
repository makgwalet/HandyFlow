package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;

/** Pure rules for money paid above what a debtor owes. */
public final class CollAgencyOverpaymentRules {

    private CollAgencyOverpaymentRules() {}

    /** The part of a payment that exceeds the balance owed (zero when the payment fits). */
    public static BigDecimal excess(BigDecimal balanceBefore, BigDecimal amount) {
        BigDecimal over = amount.subtract(balanceBefore.max(BigDecimal.ZERO));
        return over.signum() > 0 ? over : BigDecimal.ZERO;
    }

    /** How much of a reversed receipt goes back onto the balance owed: the part that was applied, not the excess. */
    public static BigDecimal restoreToBalance(BigDecimal amount, BigDecimal receiptOverpaid) {
        BigDecimal over = receiptOverpaid == null ? BigDecimal.ZERO : receiptOverpaid;
        BigDecimal applied = amount.subtract(over);
        return applied.signum() > 0 ? applied : BigDecimal.ZERO;
    }

    /** The overpaid amount left on the account after a receipt's excess is taken back. */
    public static BigDecimal overpaidAfterReversal(BigDecimal accountOverpaid, BigDecimal receiptOverpaid) {
        BigDecimal left = accountOverpaid.subtract(receiptOverpaid == null ? BigDecimal.ZERO : receiptOverpaid);
        return left.signum() > 0 ? left : BigDecimal.ZERO;
    }
}
