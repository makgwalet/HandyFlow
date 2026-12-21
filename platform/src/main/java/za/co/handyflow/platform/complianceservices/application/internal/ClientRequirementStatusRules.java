package za.co.handyflow.platform.complianceservices.application.internal;

import java.util.Locale;
import java.util.Set;

/**
 * The only states a client tender requirement line may be in. MISSING and PENDING_REVIEW are open and block submission; MET and NOT_APPLICABLE are settled.
 * Anything else (for example "OK") is refused, so it can never slip past the submit gate. The database has a matching CHECK (V1444).
 */
public final class ClientRequirementStatusRules {

    private ClientRequirementStatusRules() {}

    public static final String PENDING_REVIEW = "PENDING_REVIEW";
    public static final String MET = "MET";
    public static final String MISSING = "MISSING";
    public static final String NOT_APPLICABLE = "NOT_APPLICABLE";

    public static final Set<String> ALLOWED = Set.of(PENDING_REVIEW, MET, MISSING, NOT_APPLICABLE);

    /** The status in its stored form (trimmed, upper case), or null when it is not one of the four allowed values. */
    public static String normalise(String status) {
        if (status == null) return null;
        String s = status.trim().toUpperCase(Locale.ROOT);
        return ALLOWED.contains(s) ? s : null;
    }

    /** What is wrong with the status, in words; null when it may be used. */
    public static String problem(String status) {
        if (normalise(status) != null) return null;
        return "That is not a valid requirement status. Use PENDING_REVIEW, MET, MISSING or NOT_APPLICABLE.";
    }
}
