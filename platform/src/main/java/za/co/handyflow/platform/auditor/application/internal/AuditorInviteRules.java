package za.co.handyflow.platform.auditor.application.internal;

/** Who may take up an auditor invite with an account they already have. Pure, so it is tested without Spring. */
public final class AuditorInviteRules {

    private AuditorInviteRules() {}

    /** A refusal message, or null when the signed-in portal user may accept the invite. */
    public static String acceptProblem(String inviteEmail, String userEmail, boolean userActive) {
        if (!userActive) return "This account has been disabled";
        if (inviteEmail == null || userEmail == null || !inviteEmail.trim().equalsIgnoreCase(userEmail.trim())) {
            return "This invite was sent to a different email address. Sign in with the address it was sent to";
        }
        return null;
    }

    /** The last-seen time is written when there is none, or the stored one is at least ten minutes old. */
    public static boolean shouldRecordSeen(java.time.Instant last, java.time.Instant now) {
        return last == null || !now.isBefore(last.plusSeconds(600));
    }
}
