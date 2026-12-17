package za.co.handyflow.platform.pos.application.internal;

/**
 * L1: who may be enrolled in the loyalty programme (decision OD-11, Q18). Pure. A customer is enrolled only with a recorded consent in CRM that covers
 * loyalty; the programme must be on; a blocked customer cannot be enrolled. Nothing here decides what points are worth or how they are earned (L2).
 */
final class PosLoyaltyRules {

    private PosLoyaltyRules() {}

    /** The purpose a CRM consent must list for enrolment. */
    static final String CONSENT_PURPOSE = "LOYALTY";
    static final String ACTIVE = "ACTIVE", WITHDRAWN = "WITHDRAWN";

    static final String NEEDS_CONSENT = "This customer has not agreed to the loyalty programme. Record their consent in CRM first (purpose LOYALTY).";

    /** Null when the customer may be enrolled. */
    static String enrolProblem(boolean enabled, boolean customerFound, boolean blocked, boolean hasConsent) {
        if (!enabled) return "The loyalty programme is not turned on for this business";
        if (!customerFound) return "That customer was not found";
        if (blocked) return "A blocked customer cannot be enrolled";
        if (!hasConsent) return NEEDS_CONSENT;
        return null;
    }

    /** Null when a member may be withdrawn. A reason is needed, and one already withdrawn is left alone. */
    static String withdrawProblem(String status, String reason) {
        if (WITHDRAWN.equals(status)) return "This member has already withdrawn";
        if (reason == null || reason.isBlank()) return "Say why the member is being withdrawn";
        return null;
    }

    /** Null when the loyalty settings may be saved. Nothing to validate beyond the switch yet. */
    static String settingsProblem(Boolean enabled) { return enabled == null ? "Say whether the programme is on" : null; }
}
