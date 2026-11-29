package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The balance a bank statement showed when the books start (audit finding 1.5). Without it the reconciliation starts from
 * zero and never balances for a business that already had money in the bank. Pure.
 */
public final class BankOpeningRules {

    private BankOpeningRules() {}

    /** Null when the opening balance can be set, otherwise what is wrong. A negative amount is an overdrawn account. */
    public static String problem(BigDecimal amount, boolean hasStatementLines, LocalDate signedOffThrough) {
        if (amount == null) return "Enter the balance the bank statement showed on the go-live date";
        if (amount.signum() != 0 && amount.stripTrailingZeros().scale() > 2) return "The opening balance has more than two decimal places";
        if (signedOffThrough != null)
            return "This bank account is already signed off through " + signedOffThrough + ", so its opening balance can no longer change";
        if (hasStatementLines)
            return "Statement lines have already been added to this bank account. Set the opening balance before the first line is added";
        return null;
    }
}
