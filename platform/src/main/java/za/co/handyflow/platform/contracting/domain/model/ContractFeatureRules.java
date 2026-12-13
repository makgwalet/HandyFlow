package za.co.handyflow.platform.contracting.domain.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Which optional feature a contracts route belongs to. Core routes (contracts, parties, signing, approvals, templates) belong to none. */
public final class ContractFeatureRules {
    private ContractFeatureRules() {}

    public enum Feature { NEGOTIATION, CLAUSES, RISK, AUTHORITY, CONFIDENTIALITY, SHARING }

    private static final String UUID_RE = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final Pattern PER_CONTRACT = Pattern.compile("^/api/v1/contracts/" + UUID_RE + "/([a-z-]+)(/.*)?$");
    private static final Pattern GLOBAL = Pattern.compile("^/api/v1/contracts/([a-z-]+)(/.*)?$");

    /** The feature a path needs, or null when it needs none. {@code path} has no context path and no query string. */
    public static Feature featureFor(String path) {
        if (path == null) return null;
        Matcher m = PER_CONTRACT.matcher(path);
        if (m.matches()) {
            return switch (m.group(1)) {
                case "negotiation" -> Feature.NEGOTIATION;
                case "clauses" -> Feature.CLAUSES;
                case "risk-assessments" -> Feature.RISK;
                case "confidentiality" -> Feature.CONFIDENTIALITY;
                case "sharing" -> Feature.SHARING;
                default -> null;
            };
        }
        m = GLOBAL.matcher(path);
        if (m.matches()) {
            return switch (m.group(1)) {
                case "clauses" -> Feature.CLAUSES;
                case "risk-rules" -> Feature.RISK;
                case "authority" -> Feature.AUTHORITY;
                default -> null;
            };
        }
        return null;
    }
}
