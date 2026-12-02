package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

/** When a candidate may apply for a role from the portal, and when the agency may show a role to candidates. */
public final class RecCandidateApplyRules {

    private RecCandidateApplyRules() {}

    public static void checkCanApply(String requisitionStatus, boolean shownToCandidates, String candidateStatus,
                                     boolean hasValidConsent, boolean alreadyConsidered) {
        // A role that is closed or not shown looks the same to the candidate as one that does not exist.
        if (!"OPEN".equals(requisitionStatus) || !shownToCandidates) {
            throw new HandyFlowException("This role is not open for applications", HttpStatus.CONFLICT, "ROLE_NOT_AVAILABLE");
        }
        if ("DO_NOT_CONTACT".equals(candidateStatus)) {
            throw new HandyFlowException("You can't apply for roles through this agency right now. Please contact the agency.",
                    HttpStatus.CONFLICT, "CANDIDATE_DO_NOT_CONTACT");
        }
        if (!hasValidConsent) {
            throw new HandyFlowException("Agree to the agency keeping your details (under \"What I've agreed to\") before applying",
                    HttpStatus.CONFLICT, "CONSENT_REQUIRED");
        }
        if (alreadyConsidered) {
            throw new HandyFlowException("You have already applied for this role", HttpStatus.CONFLICT, "ALREADY_APPLIED");
        }
    }

    public static void checkVisibility(boolean visible, String summary, String requisitionStatus) {
        if (!visible) return;
        if (!"OPEN".equals(requisitionStatus)) {
            throw new HandyFlowException("Only an open role can be shown to candidates", HttpStatus.CONFLICT, "ROLE_NOT_OPEN");
        }
        if (summary == null || summary.isBlank()) {
            throw new HandyFlowException("Write the short description candidates will see", HttpStatus.BAD_REQUEST, "SUMMARY_REQUIRED");
        }
    }
}
