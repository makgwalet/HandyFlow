package za.co.handyflow.platform.accountant.application.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A suggested risk rating for a client, from what the practice already holds about them. It only suggests: the rating
 * stays whatever staff set. The weights are management defaults for the compliance officer to confirm, not a FICA
 * methodology. It cannot see things the system does not record (politically exposed persons, high-risk countries,
 * the nature of the business), so a LOW suggestion is not a clearance. Pure, so it is tested without Spring.
 */
public final class ClientRiskRules {
    private ClientRiskRules() {}

    public static final int MEDIUM_FROM = 3;
    public static final int HIGH_FROM = 6;

    public record Input(String entityType, boolean ficaCompleted, boolean hasTaxReference, boolean hasAddress,
                        Set<String> verifiedDocTypes, int expiredDocuments, int overdueDeadlines) {}

    /** Facts from the FICA risk profile. All false/null when no profile has been filled in. */
    public record ProfileFacts(boolean foreignPep, boolean otherPep, String country) {
        public static final ProfileFacts NONE = new ProfileFacts(false, false, null);
    }

    public record Factor(String text, int points) {}

    public record Result(int score, String suggested, List<Factor> factors) {}

    /** The weights and thresholds in use: the built-in defaults, or an approved rule set. */
    public record Weights(Map<String, Integer> points, int mediumFrom, int highFrom, Set<String> highRiskCountries) {
        int of(String key) { return points.getOrDefault(key, 0); }
    }

    /** Factor keys, in the order they are shown. */
    public static final List<String> KEYS = List.of("FICA_INCOMPLETE", "DOCUMENT_EXPIRED", "NO_VERIFIED_DOCUMENTS", "NO_OWNERSHIP_DOCUMENT", "NO_TRUST_DEED",
            "FOREIGN_ENTITY", "NO_TAX_REFERENCE", "NO_ADDRESS", "OVERDUE_DEADLINES_SOME", "OVERDUE_DEADLINES_MANY",
            "PEP_FOREIGN", "PEP_DOMESTIC_OR_ASSOCIATE", "HIGH_RISK_COUNTRY");

    /** The original fixed weights. The three profile factors are 0, so nothing changes until an approved rule set gives them points. */
    public static final Weights DEFAULTS = new Weights(Map.ofEntries(
            Map.entry("FICA_INCOMPLETE", 3), Map.entry("DOCUMENT_EXPIRED", 2), Map.entry("NO_VERIFIED_DOCUMENTS", 2), Map.entry("NO_OWNERSHIP_DOCUMENT", 2),
            Map.entry("NO_TRUST_DEED", 1), Map.entry("FOREIGN_ENTITY", 2), Map.entry("NO_TAX_REFERENCE", 1), Map.entry("NO_ADDRESS", 1),
            Map.entry("OVERDUE_DEADLINES_SOME", 1), Map.entry("OVERDUE_DEADLINES_MANY", 2),
            Map.entry("PEP_FOREIGN", 0), Map.entry("PEP_DOMESTIC_OR_ASSOCIATE", 0), Map.entry("HIGH_RISK_COUNTRY", 0)), MEDIUM_FROM, HIGH_FROM, Set.of());

    public static Result assess(Input in) { return assess(in, ProfileFacts.NONE, DEFAULTS); }

    public static Result assess(Input in, ProfileFacts pf, Weights w) {
        List<Factor> f = new ArrayList<>();
        if (!in.ficaCompleted()) add(f, "FICA is not marked complete", w.of("FICA_INCOMPLETE"));
        if (in.expiredDocuments() > 0)
            add(f, in.expiredDocuments() + (in.expiredDocuments() == 1 ? " FICA document has" : " FICA documents have") + " expired", w.of("DOCUMENT_EXPIRED"));
        if (in.verifiedDocTypes().isEmpty()) add(f, "No verified FICA documents on file", w.of("NO_VERIFIED_DOCUMENTS"));
        if (needsOwnership(in.entityType()) && !in.verifiedDocTypes().contains("BENEFICIAL_OWNERSHIP"))
            add(f, "No verified beneficial ownership document for a " + label(in.entityType()), w.of("NO_OWNERSHIP_DOCUMENT"));
        if ("TRUST".equals(in.entityType()) && !in.verifiedDocTypes().contains("TRUST_DEED")) add(f, "No verified trust deed", w.of("NO_TRUST_DEED"));
        if ("FOREIGN".equals(in.entityType())) add(f, "Foreign entity", w.of("FOREIGN_ENTITY"));
        if (!in.hasTaxReference()) add(f, "No tax reference number", w.of("NO_TAX_REFERENCE"));
        if (!in.hasAddress()) add(f, "No address on file", w.of("NO_ADDRESS"));
        if (in.overdueDeadlines() >= 3) add(f, in.overdueDeadlines() + " overdue tax deadlines", w.of("OVERDUE_DEADLINES_MANY"));
        else if (in.overdueDeadlines() > 0) add(f, in.overdueDeadlines() + " overdue tax deadline" + (in.overdueDeadlines() == 1 ? "" : "s"), w.of("OVERDUE_DEADLINES_SOME"));
        if (pf.foreignPep()) add(f, "A linked person is a foreign politically exposed person", w.of("PEP_FOREIGN"));
        if (pf.otherPep()) add(f, "A linked person is a domestic PEP, or a family member or associate of one", w.of("PEP_DOMESTIC_OR_ASSOCIATE"));
        if (pf.country() != null && w.highRiskCountries().contains(pf.country().trim().toUpperCase()))
            add(f, "Country " + pf.country().trim().toUpperCase() + " is on the practice's high-risk country list", w.of("HIGH_RISK_COUNTRY"));
        int score = f.stream().mapToInt(Factor::points).sum();
        return new Result(score, score >= w.highFrom() ? "HIGH" : score >= w.mediumFrom() ? "MEDIUM" : "LOW", f);
    }

    /** A factor with no points is not a factor: it adds nothing to the score and is not shown. */
    private static void add(List<Factor> f, String text, int points) { if (points > 0) f.add(new Factor(text, points)); }

    /** True when the suggestion is higher than what staff have set, so someone should look at it. */
    public static boolean worthReview(String current, String suggested) {
        return rank(suggested) > rank(current);
    }

    private static int rank(String r) { return "HIGH".equals(r) ? 2 : "MEDIUM".equals(r) ? 1 : 0; }

    private static boolean needsOwnership(String entityType) {
        return Set.of("PTY_LTD", "CC", "TRUST", "NPO", "PARTNERSHIP", "FOREIGN").contains(entityType);
    }

    private static String label(String entityType) {
        return switch (entityType) {
            case "PTY_LTD" -> "company";
            case "CC" -> "close corporation";
            case "TRUST" -> "trust";
            case "NPO" -> "non-profit";
            case "PARTNERSHIP" -> "partnership";
            case "FOREIGN" -> "foreign entity";
            default -> "client";
        };
    }
}
