package za.co.handyflow.platform.accountant.application.internal;

import java.time.LocalDate;

/** Undoing a posted journal with an equal and opposite one. Pure, so it is tested without Spring. */
public final class JournalReversalRules {
    private JournalReversalRules() {}

    public static final int MIN_REASON = 5;
    public static final int MAX_REF = 50;

    /** Null when the journal may be reversed on {@code date}, otherwise why not. */
    public static String problem(String status, String type, java.util.UUID reversedBy, java.util.UUID reverses,
                                 boolean reversalWaiting, LocalDate original, LocalDate date, String reason) {
        if (!"POSTED".equals(status)) return "Only a posted journal can be reversed";
        if (reverses != null) return "This journal is itself a reversal. Post a new journal to correct it";
        if (reversedBy != null) return "This journal has already been reversed";
        if (reversalWaiting) return "A reversal of this journal is already waiting to be posted";
        if (date == null) return "Give the date of the reversal";
        if (original != null && date.isBefore(original)) return "The reversal cannot be dated before the journal it undoes (" + original + ")";
        if (reason == null || reason.trim().length() < MIN_REASON) return "Say why the journal is being reversed";
        return null;
    }

    /** "REV-" plus the original reference, cut to fit the 50 character column. */
    public static String reference(String original) {
        String ref = "REV-" + (original == null ? "" : original.trim());
        return ref.length() <= MAX_REF ? ref : ref.substring(0, MAX_REF);
    }

    public static String description(String originalReference, String reason) {
        return "Reversal of " + originalReference + ": " + reason.trim();
    }
}
