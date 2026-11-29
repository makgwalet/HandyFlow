package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Editing and closing a bank account (audit section 2: a bank account could be created and linked but never corrected
 * or closed). A closed account keeps its history and its ledger account; it just stops being offered. Pure.
 */
public final class BankAccountRules {

    public static final Set<String> TYPES = Set.of("CURRENT", "SAVINGS", "CREDIT");

    private BankAccountRules() {}

    /** Why the details cannot be saved, or null. */
    public static String editProblem(String bankName, String accountName, String accountNumber, String branchCode, String accountType) {
        if (blank(bankName)) return "Enter the name of the bank";
        if (bankName.trim().length() > 100) return "The bank name is too long (100 characters at most)";
        if (blank(accountName)) return "Enter a name for the account";
        if (accountName.trim().length() > 100) return "The account name is too long (100 characters at most)";
        if (blank(accountNumber)) return "Enter the account number";
        if (!accountNumber.trim().matches("[0-9A-Za-z -]{1,30}")) return "The account number may have letters, digits, spaces and dashes only (30 characters at most)";
        if (!blank(branchCode) && !branchCode.trim().matches("[0-9A-Za-z -]{1,20}")) return "The branch code may have letters, digits, spaces and dashes only (20 characters at most)";
        if (accountType != null && !TYPES.contains(accountType)) return "The account type must be CURRENT, SAVINGS or CREDIT";
        return null;
    }

    /**
     * Why the account cannot be closed, or null. Statement lines not yet matched to the books would be stranded, and money
     * still in the account (by the statement) means it is not really closed.
     */
    /** The linked ledger account must be empty too: a bank account closed with money still on the books hides it from the bank list. */
    public static String closeProblem(boolean active, long unreconciledLines, BigDecimal statementBalance, BigDecimal ledgerBalance) {
        String problem = closeProblem(active, unreconciledLines, statementBalance);
        if (problem != null) return problem;
        if (ledgerBalance != null && ledgerBalance.signum() != 0)
            return "The linked ledger account still holds " + ledgerBalance.toPlainString() + ". Transfer or journal it out first";
        return null;
    }

    public static String closeProblem(boolean active, long unreconciledLines, BigDecimal statementBalance) {
        if (!active) return "This bank account is already closed";
        if (unreconciledLines > 0)
            return unreconciledLines + " statement line" + (unreconciledLines == 1 ? " is" : "s are") + " not reconciled yet. Reconcile or delete " + (unreconciledLines == 1 ? "it" : "them") + " first";
        if (statementBalance != null && statementBalance.signum() != 0)
            return "The statement balance is " + statementBalance.toPlainString() + ", not zero. Move the money out and import that line first";
        return null;
    }

    /**
     * Why money cannot be posted to or from this bank account, or null. {@code what} finishes "The bank account ..."
     * ("that received the payment", "the refund was paid from"). A closed account takes no new postings; the
     * person reopens it or picks another account, then retries from Posting problems.
     */
    public static String postingTargetProblem(boolean found, boolean open, boolean linked, String what) {
        if (!found) return "The bank account " + what + " is missing or not linked to a ledger account";
        if (!open) return "The bank account " + what + " is closed. Reopen it, or post this by hand to another account, then retry";
        if (!linked) return "The bank account " + what + " is missing or not linked to a ledger account";
        return null;
    }

    public static String reopenProblem(boolean active) {
        return active ? "This bank account is not closed" : null;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
