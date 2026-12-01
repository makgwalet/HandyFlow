package za.co.handyflow.platform.crm.application.internal;

/**
 * What happens when a new customer or web enquiry looks like one we already have. Pure, no database.
 *
 * A name that is very similar is a warning the person can override ("Create anyway"): two branches, a person and his
 * company, or two people called John Smit and John Smith are different customers. An exact email is not: it is the
 * same customer, so a web enquiry on a known email is added to that record instead of being thrown away.
 */
public final class DuplicateRules {
    /** How the refusal message starts. The web app shows "Create anyway" when it sees this, so do not reword the start. */
    public static final String SIMILAR_START = "A customer named '";
    static final int NOTE_MAX = 2000;

    private DuplicateRules() {}

    /** The warning for a name that looks like an existing one. */
    public static String similarMessage(String existingName, String newName) {
        return SIMILAR_START + existingName + "' already exists and looks very similar to '" + newName + "'. "
                + "If this is a different company or a different branch, choose Create anyway. "
                + "If it is the same one, open the existing record instead.";
    }

    /** Whether an error message is the similar-name warning (and so can be overridden). */
    public static boolean isSimilarWarning(String message) {
        return message != null && message.startsWith(SIMILAR_START) && message.contains("very similar");
    }

    /** The timeline note put on an existing customer when a web enquiry arrives on their email. */
    public static String enquiryNote(String capturedDetails) {
        String body = capturedDetails == null ? "" : capturedDetails.strip();
        String note = "New enquiry through the web form from an existing customer. A follow-up may be needed.\n" + body;
        return note.length() > NOTE_MAX ? note.substring(0, NOTE_MAX) : note;
    }

    /** The timeline note put on a lead that was created from the web although a similar name exists. */
    public static String possibleDuplicateNote(String existingName) {
        return "Possible duplicate of '" + existingName + "'. Check the Duplicates screen and merge them if they are the same.";
    }
}
