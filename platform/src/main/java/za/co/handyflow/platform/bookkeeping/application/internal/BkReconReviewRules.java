package za.co.handyflow.platform.bookkeeping.application.internal;

/**
 * When a signed bank reconciliation may be reviewed by a second person. Pure. Only the current record can be reviewed, and only once. With review separation
 * ON, the person who signed it may review it only by saying why (a one-person practice has no one else); someone else reviewing needs nothing. With it OFF
 * anyone may review, and who did is still recorded.
 */
public final class BkReconReviewRules {
    private BkReconReviewRules() {}

    public static final int MIN_REASON = 10;

    public static String problem(boolean superseded, boolean alreadyReviewed, boolean separationOn, boolean self, String reason) {
        if (superseded) return "A newer reconciliation has replaced this one. Review the current one.";
        if (alreadyReviewed) return "This reconciliation has already been reviewed.";
        if (!separationOn || !self) return null;
        if (reason == null || reason.trim().length() < MIN_REASON) {
            return "You signed this reconciliation. To review it yourself, say why (at least " + MIN_REASON + " characters), or ask someone else to review it.";
        }
        return null;
    }
}
