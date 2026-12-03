package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.util.Locale;
import java.util.Set;

/** What valid client feedback on a candidate looks like. Pure rules, no database. */
public final class RecAgencyClientFeedbackRules {
    private RecAgencyClientFeedbackRules() {}

    public static final Set<String> VERDICTS = Set.of("PROCEED", "HOLD", "REJECT");
    public static final String RECRUITER = "RECRUITER", CLIENT_PORTAL = "CLIENT_PORTAL";
    public static final int MAX_COMMENT = 1000;

    public record Clean(String verdict, Integer rating, String comment, String givenBy) {}

    /** {@code givenBy} is the client's contact who said it (the signed-in person in the portal, a typed name when the recruiter records it). */
    public static Clean check(String verdict, Integer rating, String comment, String givenBy) {
        String v = verdict == null || verdict.isBlank() ? null : verdict.trim().toUpperCase(Locale.ROOT);
        if (v == null || !VERDICTS.contains(v)) throw new IllegalArgumentException("Say whether the client wants to proceed, hold or reject this candidate");
        if (rating != null && (rating < 1 || rating > 5)) throw new IllegalArgumentException("Rate the candidate from 1 to 5, or leave it out");
        String c = comment == null || comment.isBlank() ? null : comment.trim();
        if (c != null && c.length() > MAX_COMMENT) throw new IllegalArgumentException("The comment is too long (" + MAX_COMMENT + " characters at most)");
        if ("REJECT".equals(v) && c == null) throw new IllegalArgumentException("Say why the candidate is not suitable, so the agency can learn from it");
        String by = givenBy == null || givenBy.isBlank() ? null : givenBy.trim();
        if (by == null) throw new IllegalArgumentException("Say who at the client gave this feedback");
        if (by.length() > 200) by = by.substring(0, 200);
        return new Clean(v, rating, c, by);
    }
}
