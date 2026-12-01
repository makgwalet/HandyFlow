package za.co.handyflow.platform.complianceservices.application.internal;

/**
 * Who may relax a client tender requirement, and on what terms (the practice-side twin of compliancetender.RequirementFlagRules). A line is mandatory unless
 * changed; making a mandatory or disqualifying line less strict is a downgrade and needs a written reason, which goes into the audit trail. Tightening a line
 * needs no reason.
 */
public final class ClientRequirementFlagRules {

    private ClientRequirementFlagRules() {}

    public static final int MIN_REASON_LENGTH = 10;

    public static boolean isDowngrade(boolean wasMandatory, boolean wasDisqualifying, boolean mandatory, boolean disqualifying) {
        return (wasMandatory && !mandatory) || (wasDisqualifying && !disqualifying);
    }

    /** What is wrong with the change, in words; null when it may go ahead. */
    public static String problem(boolean wasMandatory, boolean wasDisqualifying, boolean mandatory, boolean disqualifying, String reason) {
        if (wasMandatory == mandatory && wasDisqualifying == disqualifying) return "Nothing was changed.";
        if (isDowngrade(wasMandatory, wasDisqualifying, mandatory, disqualifying) && (reason == null || reason.trim().length() < MIN_REASON_LENGTH)) {
            return "Say why this requirement is being made less strict (at least " + MIN_REASON_LENGTH + " characters). It is kept in the audit trail.";
        }
        return null;
    }
}
