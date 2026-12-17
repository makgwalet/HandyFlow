package za.co.handyflow.platform.pos.application.internal;

/**
 * What POS records about its last attempt to post a closed session's sales journal (design: POS_POSTING_STATUS_DESIGN.md).
 * The status is POS's own belief ("as last attempted"), not a live view of the ledger.
 */
final class PosPostingRules {

    static final String NOT_DUE = "NOT_DUE";
    static final String POSTED  = "POSTED";
    static final String SKIPPED = "SKIPPED";
    static final String FAILED  = "FAILED";

    static final int MAX_ERROR = 500;

    private PosPostingRules() {}

    record Outcome(String status, String error) {}

    /** Nothing to post (an empty session). */
    static Outcome notDue()  { return new Outcome(NOT_DUE, null); }
    /** Posted now, or already posted earlier under the same key. */
    static Outcome posted()  { return new Outcome(POSTED, null); }
    /** The business has no Accounting, so there is nothing to post to. Deliberate, not a fault. */
    static Outcome skipped() { return new Outcome(SKIPPED, null); }

    /** A failure, with the reason cut to what the column holds. A missing reason still says something. */
    static Outcome failed(String reason) {
        String r = reason == null || reason.isBlank() ? "Unexpected error while posting the journal" : reason.trim();
        return new Outcome(FAILED, r.length() > MAX_ERROR ? r.substring(0, MAX_ERROR) : r);
    }

    /** A session closed this long ago with no posting record is reported; a newer one may still be posting. */
    static final java.time.Duration GRACE = java.time.Duration.ofMinutes(10);

    /** A closed session with no record of any posting attempt. Used only for sessions closed since tracking began. */
    static boolean neverAttempted(boolean closed, String status) { return closed && (status == null || status.isBlank()); }

    /** Whether the session belongs on a manager's needs-attention list. */
    static boolean needsAttention(String status) { return FAILED.equals(status); }
}
