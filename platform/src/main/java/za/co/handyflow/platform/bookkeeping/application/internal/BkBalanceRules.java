package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;

/** Pure arithmetic for keeping a bank account's running balance right when a line is taken out. */
public final class BkBalanceRules {
    private BkBalanceRules() {}

    /** What to add to the account balance, and to the "balance after" of every later line, when this line is deleted: money in comes back out, money out goes back in. */
    public static BigDecimal shiftOnDelete(String transactionType, BigDecimal amount) {
        return "CREDIT".equals(transactionType) ? amount.negate() : amount;
    }
}
