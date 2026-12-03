package za.co.handyflow.platform.accountant.application.internal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Checks and flags for a client's FICA risk profile. It records facts and points at what needs a person's judgement.
 * It does not rate anyone, and it keeps no list of high-risk countries: that list belongs to the compliance officer
 * and will come with the versioned risk rules. Pure, so it is tested without Spring.
 */
public final class FicaProfileRules {
    private FicaProfileRules() {}

    public static final Set<String> PEP_STATUSES = Set.of("NOT_PEP", "DOMESTIC_PEP", "FOREIGN_PEP", "FAMILY_OR_ASSOCIATE", "UNKNOWN");
    public static final Set<String> METHODS = Set.of("CLIENT_DECLARATION", "PUBLIC_SOURCES", "SCREENING_SERVICE", "OTHER");
    /** Management default for how often a profile is looked at again. For the compliance officer to confirm. */
    public static final int DEFAULT_REVIEW_MONTHS = 12;

    public record Person(String linkId, String name, String kind, String pepStatus, String method, LocalDate checkedOn) {}

    public record Flag(String level, String text) {}   // level: HIGH, REVIEW, MISSING

    /** Problems with a profile being saved; empty when fine. */
    public static List<String> profileProblems(String businessType, String country, String purpose, String sourceOfFunds, String note) {
        List<String> p = new ArrayList<>();
        if (country != null && !country.isBlank() && !country.trim().matches("[A-Za-z]{2}")) p.add("Country must be a two-letter code, for example ZA.");
        if (len(businessType) > 120) p.add("Business type is too long (120 characters at most).");
        if (len(purpose) > 300) p.add("Purpose of the relationship is too long (300 characters at most).");
        if (len(sourceOfFunds) > 300) p.add("Source of funds is too long (300 characters at most).");
        if (len(note) > 500) p.add("The screening note is too long (500 characters at most).");
        return p;
    }

    /** Problems with a PEP check being saved; empty when fine. */
    public static List<String> personProblems(String status, String method, LocalDate checkedOn, String note, LocalDate today) {
        List<String> p = new ArrayList<>();
        if (status == null || !PEP_STATUSES.contains(status)) { p.add("Choose a PEP status."); return p; }
        if ("UNKNOWN".equals(status)) return p;
        if (method == null || !METHODS.contains(method)) p.add("Say how this was checked.");
        if (checkedOn == null) p.add("Give the date it was checked.");
        else if (checkedOn.isAfter(today)) p.add("The check date cannot be in the future.");
        if (!"NOT_PEP".equals(status) && (note == null || note.isBlank())) p.add("Add a note on the position held or the relationship.");
        if (len(note) > 500) p.add("The note is too long (500 characters at most).");
        return p;
    }

    public static LocalDate defaultNextReview(LocalDate reviewedOn) { return reviewedOn.plusMonths(DEFAULT_REVIEW_MONTHS); }

    /** What a person should look at. Foreign PEP is high risk; a domestic PEP, or a family member or associate, needs an individual assessment. */
    public static List<Flag> flags(String entityType, String businessType, String country, String purpose, String sourceOfFunds,
                                   boolean ownersConfirmed, LocalDate nextReviewDue, List<Person> people, LocalDate today) {
        List<Flag> f = new ArrayList<>();
        for (Person p : people) {
            switch (p.pepStatus() == null ? "UNKNOWN" : p.pepStatus()) {
                case "FOREIGN_PEP" -> f.add(new Flag("HIGH", p.name() + " is a foreign politically exposed person. Treat as high risk: senior approval and a source-of-funds check are needed."));
                case "DOMESTIC_PEP" -> f.add(new Flag("REVIEW", p.name() + " is a domestic politically exposed person. This needs an individual assessment."));
                case "FAMILY_OR_ASSOCIATE" -> f.add(new Flag("REVIEW", p.name() + " is a family member or close associate of a politically exposed person. This needs an individual assessment."));
                case "UNKNOWN" -> f.add(new Flag("MISSING", p.name() + " has not been checked for PEP status."));
                default -> { }
            }
        }
        if (people.isEmpty() && needsOwnership(entityType)) f.add(new Flag("MISSING", "No owners, directors or trustees are linked, so nobody can be checked for PEP status."));
        if (blank(businessType)) f.add(new Flag("MISSING", "Business type is not recorded."));
        if (blank(country)) f.add(new Flag("MISSING", "Country is not recorded."));
        if (blank(purpose)) f.add(new Flag("MISSING", "Purpose of the relationship is not recorded."));
        if (blank(sourceOfFunds)) f.add(new Flag("MISSING", "Source of funds is not recorded."));
        if (needsOwnership(entityType) && !ownersConfirmed) f.add(new Flag("MISSING", "Beneficial owners have not been confirmed."));
        if (nextReviewDue != null && nextReviewDue.isBefore(today)) f.add(new Flag("REVIEW", "The profile review was due on " + nextReviewDue + "."));
        return f;
    }

    /** HIGH if any flag is high; otherwise REVIEW, then INCOMPLETE, then OK. A suggestion only: it never sets the rating. */
    public static String overall(List<Flag> flags) {
        if (flags.stream().anyMatch(x -> "HIGH".equals(x.level()))) return "HIGH";
        if (flags.stream().anyMatch(x -> "REVIEW".equals(x.level()))) return "REVIEW";
        if (flags.stream().anyMatch(x -> "MISSING".equals(x.level()))) return "INCOMPLETE";
        return "OK";
    }

    private static boolean needsOwnership(String entityType) {
        return entityType != null && Set.of("PTY_LTD", "CC", "TRUST", "NPO", "PARTNERSHIP", "FOREIGN").contains(entityType);
    }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static int len(String s) { return s == null ? 0 : s.length(); }
}
