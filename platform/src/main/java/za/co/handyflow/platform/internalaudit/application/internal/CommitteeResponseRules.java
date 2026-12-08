package za.co.handyflow.platform.internalaudit.application.internal;

/** Rules for committee members acknowledging or questioning a report in a meeting pack (V1145). Pure logic. */
public final class CommitteeResponseRules {
    private CommitteeResponseRules() {}
    public static final String INVALID_CODE = "INVALID_COMMITTEE_RESPONSE";
    public static final String STATE_CODE = "COMMITTEE_RESPONSE_STATE";
    public static final int MIN_TEXT = 10, MAX_TEXT = 1000, MAX_NOTE = 500;

    /** Null when the member may respond to this report. A cancelled meeting takes no responses, and the report must be in its pack. */
    public static String openProblem(String meetingStatus, boolean reportInPack) {
        if ("CANCELLED".equals(meetingStatus)) return "This meeting was cancelled.";
        return reportInPack ? null : "That report is not in this meeting's pack.";
    }

    public static String acknowledgeProblem(boolean alreadyAcknowledged, String note) {
        if (alreadyAcknowledged) return "You have already acknowledged this report.";
        return note != null && note.length() > MAX_NOTE ? "The note can be up to " + MAX_NOTE + " characters." : null;
    }

    public static String questionProblem(String question) {
        int n = question == null ? 0 : question.trim().length();
        return n < MIN_TEXT || n > MAX_TEXT ? "Write the question in " + MIN_TEXT + " to " + MAX_TEXT + " characters." : null;
    }

    public static String answerProblem(String kind, boolean alreadyAnswered, String answer) {
        if (!"QUESTION".equals(kind)) return "Only a question can be answered.";
        if (alreadyAnswered) return "This question has already been answered.";
        int n = answer == null ? 0 : answer.trim().length();
        return n < MIN_TEXT || n > MAX_TEXT ? "Write the answer in " + MIN_TEXT + " to " + MAX_TEXT + " characters." : null;
    }

    /** Reports in the pack that a given member has not yet acknowledged. */
    public static int unacknowledged(int reportsInPack, int acknowledgedByMember) { return Math.max(0, reportsInPack - acknowledgedByMember); }
}
