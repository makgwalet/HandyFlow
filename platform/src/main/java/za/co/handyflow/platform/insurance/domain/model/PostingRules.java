package za.co.handyflow.platform.insurance.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Pure rules for posting premium payments to Accounts. */
public final class PostingRules {
    private PostingRules() {}

    public static final String POSTED = "POSTED", WAITING = "WAITING", FAILED = "FAILED";

    /** First problem with the accounts chosen in Settings, or null. */
    public static String configProblem(boolean on, UUID expenseAccountId, UUID bankAccountId) {
        if (!on) return null;
        if (expenseAccountId == null) return "Choose the expense account premiums are charged to";
        if (bankAccountId == null) return "Choose the bank account premiums are paid from";
        return null;
    }

    /** Only a payment with an amount is posted. */
    public static boolean worthPosting(BigDecimal paidAmount) { return paidAmount != null && paidAmount.signum() > 0; }

    /** The journal's description. */
    public static String description(String policyNumber, String insurer, LocalDate dueDate) {
        return "Insurance premium " + (policyNumber == null ? "" : policyNumber) + (insurer == null || insurer.isBlank() ? "" : " (" + insurer.trim() + ")") + ", due " + dueDate;
    }

    /** Status to keep for the journal that came back: only a POSTED journal is in the ledger. */
    public static String statusOf(String journalStatus) { return "POSTED".equals(journalStatus) ? POSTED : WAITING; }

    /** Null when "unpaid" may go ahead; otherwise why not. A journal in Accounts has to be dealt with there first. */
    public static String unpayProblem(String postingStatus, String journalNumber, boolean journalStillLive) {
        if (postingStatus == null || !journalStillLive) return null;
        return "This payment was posted to Accounts" + (journalNumber == null ? "" : " as journal " + journalNumber)
                + ". Reverse that journal in Accounting first, then put the payment back as unpaid.";
    }

    /** Null when posting can be tried (again) for this payment. */
    public static String retryProblem(boolean on, String instalmentStatus, String postingStatus) {
        if (!on) return "Posting to Accounts is switched off in Settings";
        if (!"PAID".equals(instalmentStatus)) return "Only a payment that is marked paid can be posted";
        if (POSTED.equals(postingStatus) || WAITING.equals(postingStatus)) return "This payment is already in Accounts";
        return null;
    }
}
