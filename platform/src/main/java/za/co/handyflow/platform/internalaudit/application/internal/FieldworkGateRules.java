package za.co.handyflow.platform.internalaudit.application.internal;

/** The optional "fieldwork must be started" gate (V1138). Pure logic. Only engagements still in PLANNING are held back. */
public final class FieldworkGateRules {
    private FieldworkGateRules() {}
    public static final String CODE = "ENGAGEMENT_NOT_STARTED";

    /** Null when work may be added. */
    public static String problem(boolean gateOn, String engagementStatus) {
        if (!gateOn || !"PLANNING".equals(engagementStatus)) return null;
        return "This engagement has not started. Ask to start fieldwork, and have it approved, before adding workpapers, sampling plans or findings.";
    }
}
