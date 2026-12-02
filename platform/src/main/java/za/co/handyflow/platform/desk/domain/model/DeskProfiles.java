package za.co.handyflow.platform.desk.domain.model;

import java.util.List;
import java.util.Set;

/** The two ways a company can run Desk, and the ticket types each one offers. */
public final class DeskProfiles {

    public static final String BUSINESS_HELPDESK = "BUSINESS_HELPDESK";
    public static final String IT_ESM = "IT_ESM";
    public static final String DEFAULT_TYPE = "INCIDENT";

    private static final List<String> COMMON = List.of("INCIDENT", "SERVICE_REQUEST", "ENQUIRY");
    private static final List<String> BUSINESS_EXTRA = List.of("COMPLAINT", "INTERNAL", "MAINTENANCE", "VENDOR_QUERY");
    private static final List<String> ESM_EXTRA = List.of("ACCESS");

    private DeskProfiles() {}

    public static boolean isValidProfile(String p) {
        return BUSINESS_HELPDESK.equals(p) || IT_ESM.equals(p);
    }

    /** Ticket types offered by the profile (unknown profile falls back to the business helpdesk). */
    public static List<String> typesFor(String profile) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>(COMMON);
        out.addAll(IT_ESM.equals(profile) ? ESM_EXTRA : BUSINESS_EXTRA);
        return List.copyOf(out);
    }

    public static boolean isTypeAllowed(String profile, String type) {
        return type != null && Set.copyOf(typesFor(profile)).contains(type);
    }
}
