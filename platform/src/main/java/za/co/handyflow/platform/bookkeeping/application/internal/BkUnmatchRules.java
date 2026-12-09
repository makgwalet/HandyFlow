package za.co.handyflow.platform.bookkeeping.application.internal;

/** Pure rules for taking a bank line back out of its match. The first problem found, in plain words, or null when it may go ahead. */
public final class BkUnmatchRules {
    private BkUnmatchRules() {}

    public static final int MIN_REASON = 10;

    public static String problem(boolean reconciled, boolean monthOpen, String reason) {
        if (!reconciled) return "This line is not matched to anything.";
        if (!monthOpen) return "The month of this line is closed. Reopen the month first if it must change.";
        if (reason == null || reason.trim().length() < MIN_REASON) return "Say why the match is being removed (at least " + MIN_REASON + " characters).";
        return null;
    }

    /** What to tell the person after the match is removed, given whether the month's bank reconciliation had been signed off. */
    public static String advice(boolean reconciliationWasSigned) {
        return reconciliationWasSigned
                ? "This month's bank reconciliation was signed off before this change and no longer matches the lines. Check it and sign it off again."
                : "";
    }
}
