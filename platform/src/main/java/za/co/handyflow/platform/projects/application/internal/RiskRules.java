package za.co.handyflow.platform.projects.application.internal;

import java.util.Set;

/** Which risk status changes are allowed. CLOSED is final; a risk that is closed is not "mitigated" or "accepted" afterwards. */
public final class RiskRules {
    private RiskRules() {}

    /** @return null when the action is allowed, otherwise the reason it is not. */
    public static String problem(String currentStatus, String action) {
        if (currentStatus == null || action == null) return "Unknown risk action";
        String a = action.toUpperCase();
        if (!Set.of("MITIGATE", "ACCEPT", "CLOSE").contains(a)) return "Unknown action: " + action;
        if ("CLOSED".equals(currentStatus)) return "A closed risk cannot be changed. Log a new risk instead.";
        if ("MITIGATE".equals(a) && "MITIGATED".equals(currentStatus)) return "This risk is already mitigated";
        if ("ACCEPT".equals(a) && "ACCEPTED".equals(currentStatus)) return "This risk is already accepted";
        return null;
    }

    public static boolean canEdit(String currentStatus) {
        return !"CLOSED".equals(currentStatus);
    }
}
