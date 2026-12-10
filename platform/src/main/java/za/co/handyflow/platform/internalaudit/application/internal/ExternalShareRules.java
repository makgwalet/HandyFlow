package za.co.handyflow.platform.internalaudit.application.internal;

/** Rules for pointing a shared finding at one external audit engagement. */
public final class ExternalShareRules {
    private ExternalShareRules() {}

    /**
     * What is wrong with the chosen external audit engagement; null when it is fine.
     * No engagement chosen (null id) is allowed: that is the older behaviour, a finding shared with the business's auditors generally.
     * {@code status} is null when no such engagement exists for this business.
     */
    public static String engagementProblem(boolean chosen, String status) {
        if (!chosen) return null;
        if (status == null) return "That is not one of your external audit engagements.";
        if (status.equals("COMPLETED") || status.equals("ARCHIVED")) return "That external audit engagement has ended, so a finding cannot be shared into it.";
        return null;
    }
}
