package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Pure rules for linking a bank line to an existing journal line (Bookkeeping audit B2). No framework.
 * A link is only allowed when the journal line really is the other half of the bank movement.
 */
public final class BkReconcileRules {

    private BkReconcileRules() {}

    /**
     * @param txType            CREDIT (money in) or DEBIT (money out)
     * @param txAmount          the bank line's amount, positive
     * @param bankChartAccount  the chart-of-accounts line the bank account is tied to; null when not tied yet
     * @param lineAccount       the account the journal line is booked to
     */
    public record Check(String txType, BigDecimal txAmount, UUID bankChartAccount, UUID lineAccount,
                        BigDecimal lineDebit, BigDecimal lineCredit, boolean entryPosted, boolean lineAlreadyLinked) {}

    /** Null when the link is allowed; otherwise a sentence that is safe to show on screen. */
    public static String problem(Check c) {
        if (c.bankChartAccount() == null) return "This bank account is not tied to an account in the chart yet.";
        if (!c.entryPosted()) return "That journal entry is still a draft. Post it first.";
        if (c.lineAlreadyLinked()) return "That journal line is already matched to another bank line.";
        if (!c.bankChartAccount().equals(c.lineAccount())) return "That journal line is not on this bank account.";
        boolean moneyIn = "CREDIT".equals(c.txType());
        BigDecimal side = moneyIn ? c.lineDebit() : c.lineCredit();
        if (side == null || side.signum() == 0) {
            return moneyIn ? "Money came in, so the journal line must be a debit to the bank account."
                           : "Money went out, so the journal line must be a credit to the bank account.";
        }
        if (side.compareTo(c.txAmount()) != 0) return "The amounts differ: the bank line is " + c.txAmount().toPlainString()
                + " and the journal line is " + side.toPlainString() + ".";
        return null;
    }
}
