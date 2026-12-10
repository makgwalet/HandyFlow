package za.co.handyflow.platform.auditor.application.internal;

/** Rules for a firm sending a request item into a linked business's evidence requests. Pure, so tested without Spring or a database. */
public final class FirmRequestBridgeRules {

    private FirmRequestBridgeRules() {}

    public static final int TITLE_MAX = 200;

    /** Why an item cannot be sent now, or null. Only an item still waiting to be answered goes; one sent before is not sent twice. */
    public static String sendProblem(String itemStatus, String effectiveLinkStatus, boolean requestsAllowed, boolean alreadySent) {
        String link = linkProblem(effectiveLinkStatus, requestsAllowed);
        if (link != null) return link;
        if (alreadySent) return "This item has already been sent to the client";
        if (!"REQUESTED".equals(itemStatus)) return "Only an item that is still requested can be sent to the client";
        return null;
    }

    /** The link must be active, within its dates, and the business must allow requests. The same test applies to reading its answers. */
    public static String linkProblem(String effectiveLinkStatus, boolean requestsAllowed) {
        if (!"ACTIVE".equals(effectiveLinkStatus)) return "This client's business is not linked to you at the moment";
        if (!requestsAllowed) return "The client has chosen not to receive requests through this link";
        return null;
    }

    /** The evidence-request title is limited; a longer item title is cut and its full text goes first in the description. */
    public static String requestTitle(String itemTitle) {
        String t = itemTitle == null ? "" : itemTitle.trim();
        if (t.length() <= TITLE_MAX) return t;
        return t.substring(0, TITLE_MAX - 1).trim() + "…";
    }

    public static String requestDescription(String itemTitle, String itemDescription) {
        String t = itemTitle == null ? "" : itemTitle.trim();
        String d = itemDescription == null || itemDescription.isBlank() ? null : itemDescription.trim();
        boolean cut = t.length() > TITLE_MAX;
        if (cut && d != null) return t + "\n\n" + d;
        if (cut) return t;
        return d;
    }

    public static String noteProblem(String note, boolean required) {
        if (required && (note == null || note.isBlank())) return "Say why it is being sent back";
        if (note != null && note.length() > 4000) return "That is too long (4 000 characters at most)";
        return null;
    }
}
