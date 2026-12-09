package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.List;

/**
 * Guardrails for AI assistance (G20). Pure rules. AI in Internal Audit is read-only, off by default, and sees only what the person asking can already open.
 * It never writes, issues, approves or deletes anything, and its output is a suggestion for a person to check, never a verdict or a claim of conformity.
 * Nothing here calls a model; no provider is chosen.
 */
public final class AuditAiRules {
    private AuditAiRules() {}

    public static final boolean READ_ONLY = true;
    /** Features that exist. None yet: this patch only builds the guardrails. */
    public static final List<String> FEATURES = List.of();
    public static final String CHECK = "ACCESS_CHECK";

    public enum Outcome { ALLOWED, REFUSED_OFF, REFUSED_NO_ENGAGEMENT, REFUSED_NO_ACCESS }

    /**
     * The decision for one request. {@code engagementGiven} is whether an engagement was named; {@code mayOpenEngagement} is the answer of the usual engagement
     * access check for the person asking (including entity scoping). AI has no access of its own.
     */
    public static Outcome decide(boolean enabled, boolean engagementGiven, boolean mayOpenEngagement) {
        if (!enabled) return Outcome.REFUSED_OFF;
        if (!engagementGiven) return Outcome.REFUSED_NO_ENGAGEMENT;
        return mayOpenEngagement ? Outcome.ALLOWED : Outcome.REFUSED_NO_ACCESS;
    }

    public static String message(Outcome o) {
        return switch (o) {
            case ALLOWED -> "AI assistance may use this engagement's records for you. It is read-only and sees only what you can already open.";
            case REFUSED_OFF -> "AI assistance is switched off for your business.";
            case REFUSED_NO_ENGAGEMENT -> "AI assistance works on one engagement at a time. Choose an engagement.";
            case REFUSED_NO_ACCESS -> "You cannot open that engagement, so AI assistance cannot use it for you either.";
        };
    }

    public enum Status { MET, NOT_MET, ATTENTION }
    public record Check(String key, String title, Status status, String reason) {}

    /** Facts the readiness check reads from the system. They are what the system can see, not proof that the whole chain has been tested end to end. */
    public record Facts(boolean aiPermissionsExist, int auditPermissions, boolean engagementScoping, boolean entityScoping,
                        int migrationFiles, int servedFromDocuments, int fallbacksLast7Days, long accessLogRows7d, long trailRows7d) {}

    public static List<Check> readiness(Facts f) {
        Check perms = f.aiPermissionsExist() && f.auditPermissions() > 5
                ? new Check("PERMISSIONS", "Permissions", Status.MET, "The Internal Audit permissions are split and the two AI permissions exist (held by administrators only until granted).")
                : new Check("PERMISSIONS", "Permissions", Status.NOT_MET, "The AI permissions or the split audit permissions are missing.");
        Check scope = f.engagementScoping()
                ? new Check("ENGAGEMENT_SCOPING", "Engagement scoping", Status.MET, "Engagement scoping is on: AI would see only engagements the person is assigned to or created" + (f.entityScoping() ? ", within their legal entities." : "."))
                : new Check("ENGAGEMENT_SCOPING", "Engagement scoping", Status.ATTENTION, "Engagement scoping is off, so anyone with audit read access can open every engagement, and AI would see every engagement for them. Decide whether that is intended before switching AI on.");
        Check docs;
        if (f.migrationFiles() == 0) docs = new Check("DOCUMENT_STORAGE", "Document storage", Status.NOT_MET, "No workpaper file has been looked at by the move to the document store, so files are still in the database.");
        else if (f.fallbacksLast7Days() > 0) docs = new Check("DOCUMENT_STORAGE", "Document storage", Status.ATTENTION, f.fallbacksLast7Days() + " time(s) in the last 7 days the document store could not give back the right file. Find out why first.");
        else docs = new Check("DOCUMENT_STORAGE", "Document storage", Status.MET, f.servedFromDocuments() + " of " + f.migrationFiles() + " stored file version(s) are served from the document store; the rest are read from the database through the same checks.");
        Check log = f.accessLogRows7d() + f.trailRows7d() > 0
                ? new Check("AUDIT_LOGGING", "Audit logging", Status.MET, "File access and changes were logged in the last 7 days. Every AI request will be logged too.")
                : new Check("AUDIT_LOGGING", "Audit logging", Status.ATTENTION, "Nothing was logged in the last 7 days, so there is nothing to show that logging is working. Open a workpaper and check again.");
        return List.of(perms, scope, docs, log);
    }

    /** All four met. AI should not be switched on while any is not. */
    public static boolean ready(List<Check> checks) { return checks.stream().allMatch(c -> c.status() == Status.MET); }
}
