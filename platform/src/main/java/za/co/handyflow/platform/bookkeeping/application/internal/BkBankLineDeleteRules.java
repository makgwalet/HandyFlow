package za.co.handyflow.platform.bookkeeping.application.internal;

/** Pure rules for deleting an imported bank line (for example one imported twice by mistake). The first problem found, in plain words, or null. */
public final class BkBankLineDeleteRules {
    private BkBankLineDeleteRules() {}

    public static final int MIN_REASON = 10;

    public static String problem(boolean reconciled, boolean monthOpen, int openQueries, String reason) {
        if (reconciled) return "This line is matched to a journal. Remove the match first (Unmatch, or Undo categorisation), then delete it.";
        if (!monthOpen) return "The month of this line is closed. Reopen the month first if it must change.";
        if (openQueries > 0) return "An open client query is about this line. Close the query first.";
        if (reason == null || reason.trim().length() < MIN_REASON) return "Say why the line is being deleted (at least " + MIN_REASON + " characters).";
        return null;
    }
}
