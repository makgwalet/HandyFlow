package za.co.handyflow.platform.internalaudit.application.internal;

/** Rules for the minutes of a held committee meeting (V1148). Pure logic. */
public final class CommitteeMinutesRules {
    private CommitteeMinutesRules() {}
    public static final String INVALID_CODE = "INVALID_COMMITTEE_MINUTES";
    public static final String STATE_CODE = "COMMITTEE_MINUTES_STATE";
    public static final int MIN_BODY = 20, MAX_BODY = 20000;

    /** Minutes are for a meeting that has been held, and cannot change once approved. */
    public static String saveProblem(String meetingStatus, String minutesStatus, String body) {
        if (!"HELD".equals(meetingStatus)) return "Minutes can be written once the meeting is marked as held.";
        if ("APPROVED".equals(minutesStatus)) return "The minutes are approved and can no longer be changed.";
        int n = body == null ? 0 : body.trim().length();
        return n < MIN_BODY || n > MAX_BODY ? "Write the minutes in " + MIN_BODY + " to " + MAX_BODY + " characters." : null;
    }

    public static String approveProblem(String minutesStatus) {
        if (minutesStatus == null) return "There are no minutes to approve yet.";
        return "APPROVED".equals(minutesStatus) ? "The minutes are already approved." : null;
    }
}
