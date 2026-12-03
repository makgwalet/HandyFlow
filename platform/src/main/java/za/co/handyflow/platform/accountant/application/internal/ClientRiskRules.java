package za.co.handyflow.platform.accountant.application.internal;

import java.util.ArrayList;
import java.util.List;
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

    public record Factor(String text, int points) {}

    public record Result(int score, String suggested, List<Factor> factors) {}

    public static Result assess(Input in) {
        List<Factor> f = new ArrayList<>();
        if (!in.ficaCompleted()) f.add(new Factor("FICA is not marked complete", 3));
        if (in.expiredDocuments() > 0)
            f.add(new Factor(in.expiredDocuments() + (in.expiredDocuments() == 1 ? " FICA document has" : " FICA documents have") + " expired", 2));
        if (in.verifiedDocTypes().isEmpty()) f.add(new Factor("No verified FICA documents on file", 2));
        if (needsOwnership(in.entityType()) && !in.verifiedDocTypes().contains("BENEFICIAL_OWNERSHIP"))
            f.add(new Factor("No verified beneficial ownership document for a " + label(in.entityType()), 2));
        if ("TRUST".equals(in.entityType()) && !in.verifiedDocTypes().contains("TRUST_DEED"))
            f.add(new Factor("No verified trust deed", 1));
        if ("FOREIGN".equals(in.entityType())) f.add(new Factor("Foreign entity", 2));
        if (!in.hasTaxReference()) f.add(new Factor("No tax reference number", 1));
        if (!in.hasAddress()) f.add(new Factor("No address on file", 1));
        if (in.overdueDeadlines() >= 3) f.add(new Factor(in.overdueDeadlines() + " overdue tax deadlines", 2));
        else if (in.overdueDeadlines() > 0) f.add(new Factor(in.overdueDeadlines() + " overdue tax deadline" + (in.overdueDeadlines() == 1 ? "" : "s"), 1));
        int score = f.stream().mapToInt(Factor::points).sum();
        return new Result(score, score >= HIGH_FROM ? "HIGH" : score >= MEDIUM_FROM ? "MEDIUM" : "LOW", f);
    }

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
