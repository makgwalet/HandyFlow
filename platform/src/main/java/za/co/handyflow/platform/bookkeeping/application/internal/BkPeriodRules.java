package za.co.handyflow.platform.bookkeeping.application.internal;

/** Pure rules for closing and reopening a client's month (Bookkeeping audit B6, B7). No framework. */
public final class BkPeriodRules {

    private BkPeriodRules() {}

    public static final int MIN_CLOSE_NOTE = 5;
    public static final int MIN_REOPEN_REASON = 10;

    /** What is still open in the month, in a sentence; empty when nothing is. */
    public static String blockers(int unreconciled, int drafts) { return blockers(unreconciled, drafts, 0, 0); }

    /** The same, also naming bank accounts with no signed reconciliation for the month and client queries still unanswered. */
    public static String blockers(int unreconciled, int drafts, int unsignedBanks, int openQueries) { return blockers(unreconciled, drafts, unsignedBanks, openQueries, 0); }

    /** The same, also naming signed reconciliations still waiting for a second person's review (only counted when the review setting is on). */
    public static String blockers(int unreconciled, int drafts, int unsignedBanks, int openQueries, int unreviewed) {
        StringBuilder sb = new StringBuilder();
        if (unreconciled > 0) sb.append(unreconciled).append(unreconciled == 1 ? " bank line is" : " bank lines are").append(" not reconciled");
        if (drafts > 0) {
            if (sb.length() > 0) sb.append(" and ");
            sb.append(drafts).append(drafts == 1 ? " journal is" : " journals are").append(" still a draft");
        }
        if (unsignedBanks > 0) {
            if (sb.length() > 0) sb.append(" and ");
            sb.append(unsignedBanks).append(unsignedBanks == 1 ? " bank account has" : " bank accounts have").append(" no signed reconciliation");
        }
        if (openQueries > 0) {
            if (sb.length() > 0) sb.append(" and ");
            sb.append(openQueries).append(openQueries == 1 ? " client query is" : " client queries are").append(" unanswered");
        }
        if (unreviewed > 0) {
            if (sb.length() > 0) sb.append(" and ");
            sb.append(unreviewed).append(unreviewed == 1 ? " reconciliation is" : " reconciliations are").append(" not yet reviewed");
        }
        return sb.toString();
    }

    /**
     * Null when the month may close. With anything still open, closing needs the person to say they know and to give a
     * note, because drafts cannot be deleted and a month can hold bank lines the client will never explain.
     */
    public static String closeProblem(int unreconciled, int drafts, boolean acknowledged, String note) {
        return closeProblem(unreconciled, drafts, 0, 0, acknowledged, note);
    }

    public static String closeProblem(int unreconciled, int drafts, int unsignedBanks, int openQueries, boolean acknowledged, String note) {
        return closeProblem(unreconciled, drafts, unsignedBanks, openQueries, 0, acknowledged, note);
    }

    public static String closeProblem(int unreconciled, int drafts, int unsignedBanks, int openQueries, int unreviewed, boolean acknowledged, String note) {
        if (unreconciled <= 0 && drafts <= 0 && unsignedBanks <= 0 && openQueries <= 0 && unreviewed <= 0) return null;
        String what = blockers(unreconciled, drafts, unsignedBanks, openQueries, unreviewed);
        if (!acknowledged) return what.substring(0, 1).toUpperCase() + what.substring(1)
                + ". Close anyway only after saying why.";
        if (note == null || note.trim().length() < MIN_CLOSE_NOTE) return "Say why the month is closing with " + what + " (at least "
                + MIN_CLOSE_NOTE + " characters).";
        return null;
    }

    public static String reopenProblem(String reason) {
        if (reason == null || reason.trim().length() < MIN_REOPEN_REASON) {
            return "Give a reason for reopening the month (at least " + MIN_REOPEN_REASON + " characters).";
        }
        return null;
    }
}
