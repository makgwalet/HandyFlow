package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

/**
 * A candidate may ask to have their details erased. The agency can only do it once nothing is in progress for them: an erased person
 * cannot be screened, submitted or placed. Finished placements and their invoices stay, with the person's details removed.
 */
public final class RecAgencyErasureRules {

    public static final String PENDING = "PENDING";
    public static final String COMPLETED = "COMPLETED";
    public static final String REFUSED = "REFUSED";

    private RecAgencyErasureRules() {}

    /** Why the erasure cannot go ahead yet, or null when it can. */
    public static String blocker(int openApplications, int liveEngagements) {
        if (openApplications > 0) {
            return "This candidate still has " + openApplications + (openApplications == 1 ? " open application" : " open applications")
                    + ". Reject or withdraw them first.";
        }
        if (liveEngagements > 0) {
            return "This candidate still has " + liveEngagements + (liveEngagements == 1 ? " placement in progress" : " placements in progress")
                    + " (submitted, offered or inside the guarantee period). Finish or close them first.";
        }
        return null;
    }

    public static void checkCanComplete(String requestStatus, int openApplications, int liveEngagements) {
        checkPending(requestStatus);
        String blocker = blocker(openApplications, liveEngagements);
        if (blocker != null) throw new HandyFlowException(blocker, HttpStatus.CONFLICT, "ERASURE_BLOCKED");
    }

    public static void checkCanRefuse(String requestStatus, String note) {
        checkPending(requestStatus);
        if (note == null || note.isBlank()) {
            throw new HandyFlowException("Say why the request is being refused, so the candidate can be told", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        }
    }

    public static void checkCanRequest(String candidateStatus, boolean pendingExists) {
        if ("ERASED".equals(candidateStatus)) {
            throw new HandyFlowException("These details have already been erased", HttpStatus.CONFLICT, "ALREADY_ERASED");
        }
        if (pendingExists) {
            throw new HandyFlowException("You have already asked for your details to be erased. The agency has not answered yet.",
                    HttpStatus.CONFLICT, "ERASURE_PENDING");
        }
    }

    private static void checkPending(String status) {
        if (!PENDING.equals(status)) {
            throw new HandyFlowException("This request has already been " + status.toLowerCase(java.util.Locale.ROOT), HttpStatus.CONFLICT, "ERASURE_DECIDED");
        }
    }
}
