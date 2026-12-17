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
    /** Saved with the close, before the post is tried. Replaced by the outcome; one that stays is a fact worth a look. */
    static final String PENDING = "PENDING";

    static final int MAX_ERROR = 500;

    private PosPostingRules() {}

    /** {@code entryId} and {@code total} are set only for a post that Accounting confirmed (the journal's own debit total). */
    record Outcome(String status, String error, java.util.UUID entryId, java.math.BigDecimal total) {
        Outcome(String status, String error) { this(status, error, null, null); }
    }

    /** Posted, with the journal Accounting holds for the shift. */
    static Outcome posted(java.util.UUID entryId, java.math.BigDecimal total) { return new Outcome(POSTED, null, entryId, total); }

    /** True when the shift now totals something other than what its journal holds. Compared in cents, ignoring the sign. */
    static boolean differs(java.math.BigDecimal postedTotal, java.math.BigDecimal currentTotal) {
        if (postedTotal == null || currentTotal == null) return false;   // unknown is not a difference
        return postedTotal.abs().setScale(2, java.math.RoundingMode.HALF_UP).compareTo(currentTotal.abs().setScale(2, java.math.RoundingMode.HALF_UP)) != 0;
    }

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

    /** A shift still PENDING after the grace period: the post was started (or due) and no outcome was ever recorded. */
    static boolean stalePending(String status, java.time.Instant closedAt, java.time.Instant now) {
        return PENDING.equals(status) && closedAt != null && closedAt.isBefore(now.minus(GRACE));
    }

    /**
     * The date a shift's journal carries. Off (the default): the day of posting, as before. On: the day the shift closed in
     * South African time, so a repost a week later does not land in the later week. A shift with no close time falls back to today.
     */
    static java.time.LocalDate journalDate(boolean onShiftDate, java.time.Instant closedAt, java.time.LocalDate today) {
        if (!onShiftDate || closedAt == null) return today;
        return closedAt.atZone(java.time.ZoneId.of("Africa/Johannesburg")).toLocalDate();
    }

    /** Whether the session belongs on a manager's needs-attention list. */
    static boolean needsAttention(String status) { return FAILED.equals(status); }
}
