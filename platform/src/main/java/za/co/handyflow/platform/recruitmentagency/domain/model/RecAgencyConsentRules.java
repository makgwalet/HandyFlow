package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.time.LocalDate;
import java.util.Set;

/**
 * What a candidate agrees to, and when that agreement lapses. The wording is versioned so each record says which wording was shown:
 * change {@link #VERSION} whenever {@link #STATEMENT} changes.
 */
public final class RecAgencyConsentRules {

    public static final String VERSION = "2026-12a";

    public static final String STATEMENT =
            "I agree that this agency may keep my CV and contact details, and may share my CV and details with its clients "
            + "for the roles it considers me for. I understand I can ask to see, correct or delete my details, or withdraw this "
            + "agreement, at any time.";

    public static final Set<String> PURPOSES = Set.of("TALENT_DATABASE", "SUBMISSION_TO_CLIENTS");
    public static final Set<String> SOURCES = Set.of("WRITTEN", "EMAIL", "VERBAL", "ONLINE");

    /** How long a consent lasts when no end date is given. */
    public static final int DEFAULT_MONTHS = 24;
    public static final int MAX_MONTHS = 60;

    private RecAgencyConsentRules() {}

    /** The end date: the one given, or the default period after the grant date. */
    public static LocalDate expiryFor(LocalDate grantedOn, LocalDate requested) {
        return requested != null ? requested : grantedOn.plusMonths(DEFAULT_MONTHS);
    }

    /** Null when the record is usable, otherwise what to tell the person. */
    public static String problem(String purpose, String source, LocalDate grantedOn, LocalDate expiresOn, LocalDate today) {
        if (purpose == null || !PURPOSES.contains(purpose)) return "Choose what the candidate agreed to.";
        if (source == null || !SOURCES.contains(source)) return "Choose how the agreement was given.";
        if (grantedOn == null) return "Enter the date the agreement was given.";
        if (grantedOn.isAfter(today)) return "The agreement date cannot be in the future.";
        LocalDate end = expiryFor(grantedOn, expiresOn);
        if (end.isBefore(grantedOn)) return "The end date cannot be before the date it was given.";
        if (end.isAfter(grantedOn.plusMonths(MAX_MONTHS))) return "A consent cannot run for more than " + MAX_MONTHS + " months.";
        return null;
    }
}
