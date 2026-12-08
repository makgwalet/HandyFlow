package za.co.handyflow.platform.internalaudit.application.internal;

/** Rules for pointing a methodology requirement at workpaper files (V1149). Pure logic. */
public final class MethodologyEvidenceRules {
    private MethodologyEvidenceRules() {}
    public static final String STATE_CODE = "METHODOLOGY_EVIDENCE_STATE";
    public static final int MAX_PER_REQUIREMENT = 20;

    /** Null when the link may be made. */
    public static String linkProblem(String engagementStatus, boolean engagementFollowsVersion, boolean itemInVersion, boolean workpaperInEngagement, boolean workpaperDeleted, boolean alreadyLinked, int linkedAlready) {
        if ("CLOSED".equals(engagementStatus)) return "This engagement is closed.";
        if (!engagementFollowsVersion) return "This engagement is not following a methodology version yet.";
        if (!itemInVersion) return "That requirement is not part of the version this engagement follows.";
        if (!workpaperInEngagement) return "That workpaper file is not in this engagement.";
        if (workpaperDeleted) return "That workpaper file has been deleted.";
        if (alreadyLinked) return "That workpaper file is already linked to this requirement.";
        return linkedAlready >= MAX_PER_REQUIREMENT ? "A requirement can point at up to " + MAX_PER_REQUIREMENT + " workpaper files." : null;
    }

    public static String unlinkProblem(String engagementStatus) {
        return "CLOSED".equals(engagementStatus) ? "This engagement is closed." : null;
    }

    /** Null when a requirement may be pointed at a programme step. */
    public static String stepLinkProblem(String engagementStatus, boolean engagementFollowsVersion, boolean itemInVersion, boolean stepInEngagement, boolean alreadyLinked, int linkedAlready) {
        if ("CLOSED".equals(engagementStatus)) return "This engagement is closed.";
        if (!engagementFollowsVersion) return "This engagement is not following a methodology version yet.";
        if (!itemInVersion) return "That requirement is not part of the version this engagement follows.";
        if (!stepInEngagement) return "That programme step is not in this engagement.";
        if (alreadyLinked) return "That programme step is already linked to this requirement.";
        return linkedAlready >= MAX_PER_REQUIREMENT ? "A requirement can point at up to " + MAX_PER_REQUIREMENT + " programme steps." : null;
    }
}
