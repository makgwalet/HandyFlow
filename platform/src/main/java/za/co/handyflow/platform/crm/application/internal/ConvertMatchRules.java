package za.co.handyflow.platform.crm.application.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Before a won lead becomes a customer: does it look like a customer we already have? Pure, no database.
 *
 * The same phone number, VAT number or name (ignoring Pty, Ltd and the like) or a very similar name counts as a match. (The email
 * needs no check: it is already unique across active records.) A pair a person has dismissed as "not duplicates" is not a match.
 * A match does not forbid the conversion. It needs a written reason, which is kept on the timeline and in the audit log. Nothing is
 * merged or changed here.
 */
public final class ConvertMatchRules {
    /** How the refusal message starts. The web app shows the match dialog when it sees this, so do not reword the start. */
    public static final String MATCH_START = "This lead looks like an existing customer";
    /** At most this many matches are listed, strongest first. */
    public static final int MAX_MATCHES = 5;

    public record Candidate(UUID id, String name, String phone, String taxNumber) {}
    public record Match(UUID id, String name, List<String> reasons) {}

    private ConvertMatchRules() {}

    public static List<Match> find(Candidate lead, List<Candidate> customers, Set<String> dismissedPairs, BiPredicate<String, String> similar) {
        String phone = DuplicateMatcher.normalisePhone(lead.phone());
        String tax = DuplicateMatcher.normaliseTax(lead.taxNumber());
        String name = DuplicateMatcher.normaliseName(lead.name());
        List<Match> found = new ArrayList<>();
        for (Candidate c : customers) {
            if (c.id().equals(lead.id())) continue;
            if (dismissedPairs.contains(DuplicateMatcher.pairKey(lead.id(), c.id()))) continue;
            List<String> why = new ArrayList<>();
            if (tax != null && tax.equals(DuplicateMatcher.normaliseTax(c.taxNumber()))) why.add(DuplicateMatcher.SAME_TAX);
            if (phone != null && phone.equals(DuplicateMatcher.normalisePhone(c.phone()))) why.add(DuplicateMatcher.SAME_PHONE);
            String other = DuplicateMatcher.normaliseName(c.name());
            if (name.length() >= 3 && name.equals(other)) why.add(DuplicateMatcher.SAME_NAME);
            else if (name.length() >= 5 && other.length() >= 5 && similar.test(name, other)) why.add(DuplicateMatcher.SIMILAR_NAME);
            if (!why.isEmpty()) found.add(new Match(c.id(), c.name(), why));
        }
        found.sort((a, b) -> Integer.compare(rank(a), rank(b)));
        return found.size() > MAX_MATCHES ? List.copyOf(found.subList(0, MAX_MATCHES)) : List.copyOf(found);
    }

    /** Strongest evidence first: VAT number, then phone, then name. */
    private static int rank(Match m) {
        if (m.reasons().contains(DuplicateMatcher.SAME_TAX)) return 0;
        if (m.reasons().contains(DuplicateMatcher.SAME_PHONE)) return 1;
        if (m.reasons().contains(DuplicateMatcher.SAME_NAME)) return 2;
        return 3;
    }

    /**
     * What to record, or a refusal. No matches: nothing to record, and any reason sent is ignored. Matches: a written reason is needed.
     * Returns the cleaned reason, or null when there were no matches.
     */
    public static String checkOverride(List<Match> matches, String overrideReason) {
        if (matches.isEmpty()) return null;
        String reason = ConversionRules.cleanReason(overrideReason);
        if (reason == null) {
            throw new IllegalStateException(MATCH_START + ": '" + matches.get(0).name() + "'"
                    + (matches.size() > 1 ? " and " + (matches.size() - 1) + " more" : "")
                    + ". Open the existing customer or merge the two. If this is a different customer, convert it with a reason.");
        }
        return reason;
    }

    /** The audit line for a conversion. */
    public static String auditText(List<Match> matches, String reason) {
        if (reason == null) return "Lead became a customer";
        return "Lead became a customer although it looks like '" + matches.get(0).name() + "'. Reason: " + reason;
    }
}
