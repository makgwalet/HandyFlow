package za.co.handyflow.platform.bookkeeping.application.internal;

import java.util.UUID;

/** Pure rules for who may post a journal (Bookkeeping audit B4). No framework. */
public final class BkJournalRules {

    private BkJournalRules() {}

    public static final int MIN_REASON = 10;

    public static boolean isSelf(UUID preparedBy, UUID postedBy) {
        return preparedBy != null && preparedBy.equals(postedBy);
    }

    /**
     * Null when the post may go ahead. With the business's switch on, the person who prepared a journal may post it only
     * by saying why (a one-person practice has no one else); someone else posting it needs nothing.
     */
    public static String selfPostProblem(boolean separationOn, boolean self, String reason) {
        if (!separationOn || !self) return null;
        if (reason == null || reason.trim().length() < MIN_REASON) {
            return "You prepared this journal. To post it yourself, say why (at least " + MIN_REASON + " characters), or ask someone else to post it.";
        }
        return null;
    }
}
