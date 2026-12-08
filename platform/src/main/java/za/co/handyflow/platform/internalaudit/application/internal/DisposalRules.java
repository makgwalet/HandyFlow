package za.co.handyflow.platform.internalaudit.application.internal;

/** Pure rules for recording a decision to dispose of an engagement's records. The software never deletes anything. */
public final class DisposalRules {
    private DisposalRules() {}

    public static final String CODE = "AUDIT_DISPOSAL";
    public static final int MIN_TEXT = 10;

    /** Null when disposal may be requested. {@code retentionState} is the name of {@link RetentionRules.State}. */
    public static String requestProblem(String retentionState, boolean openRequest, boolean alreadyApproved, String reason) {
        if (reason == null || reason.trim().length() < MIN_TEXT) return "Say why the records are to be disposed of (at least " + MIN_TEXT + " characters).";
        if ("HELD".equals(retentionState)) return "The records are under a legal hold.";
        if (!"PAST_RETENTION".equals(retentionState)) return "Only a closed engagement that is past its retention period can be put forward for disposal.";
        if (alreadyApproved) return "Disposal of these records has already been approved.";
        return openRequest ? "A disposal request for this engagement is already waiting for a decision." : null;
    }

    /**
     * Null when the decision may be recorded. A person normally does not decide their own request; they may when they say why.
     * An approval is refused if the records have come under a legal hold since the request.
     */
    public static String decideProblem(String status, boolean approve, boolean sameAsRequester, String note, boolean heldNow) {
        if (!"REQUESTED".equals(status)) return "That request has already been decided.";
        if (approve && heldNow) return "The records are now under a legal hold, so disposal cannot be approved.";
        boolean noteOk = note != null && note.trim().length() >= MIN_TEXT;
        if (!approve && !noteOk) return "Say why the request is rejected (at least " + MIN_TEXT + " characters).";
        if (approve && sameAsRequester && !noteOk) return "You asked for this disposal. To approve it yourself, say why (at least " + MIN_TEXT + " characters).";
        return null;
    }

    /** The requester may withdraw their own open request. */
    public static String withdrawProblem(String status, boolean isRequester) {
        if (!"REQUESTED".equals(status)) return "That request has already been decided.";
        return isRequester ? null : "Only the person who asked can withdraw the request.";
    }
}
