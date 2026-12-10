package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.Set;

/** Rules for releasing an issued document to the client's business. Pure, so tested without Spring or a database. */
public final class ReleaseRules {

    private ReleaseRules() {}

    public static final Set<String> KINDS = Set.of("ENGAGEMENT_LETTER", "REPRESENTATION_LETTER", "AUDIT_REPORT");

    public static String label(String kind) {
        return switch (kind == null ? "" : kind) {
            case "ENGAGEMENT_LETTER" -> "Engagement letter";
            case "REPRESENTATION_LETTER" -> "Representation letter for you to sign";
            case "AUDIT_REPORT" -> "Audit report";
            default -> kind;
        };
    }

    /** The document must be at the stage where it is meant to reach the client; drafts and replaced versions never are. */
    public static String sourceProblem(String kind, String status) {
        if (kind == null || !KINDS.contains(kind)) return "Choose which document to release";
        boolean ok = switch (kind) {
            case "ENGAGEMENT_LETTER" -> "ISSUED".equals(status) || "SIGNED".equals(status);
            case "REPRESENTATION_LETTER" -> "REQUESTED".equals(status);
            default -> "ISSUED".equals(status);
        };
        if (ok) return null;
        return switch (kind) {
            case "ENGAGEMENT_LETTER" -> "Only an issued or signed engagement letter can be released";
            case "REPRESENTATION_LETTER" -> "Only a representation letter that has been requested can be released";
            default -> "Only an issued report can be released";
        };
    }

    /** Why nothing can be released to this client now. The link must be active, within its dates, and allow documents. */
    public static String linkProblem(String effectiveLinkStatus, boolean releasesAllowed) {
        if (!"ACTIVE".equals(effectiveLinkStatus)) return "This client's business is not linked to you at the moment, so nothing can be sent";
        if (!releasesAllowed) return "The client has chosen not to receive documents through this link";
        return null;
    }

    public static String title(String kind, int version, String engagementName) {
        return label(kind) + " (version " + version + ") - " + engagementName;
    }

    public static String ackProblem(boolean alreadyAcknowledged, String note) {
        if (alreadyAcknowledged) return "Receipt has already been acknowledged";
        if (note != null && note.length() > 2000) return "The note is too long (2 000 characters at most)";
        return null;
    }
}
