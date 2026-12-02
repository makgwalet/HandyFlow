package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

/** Who may be invited to the candidate portal, and what a candidate is told about an application. */
public final class RecCandidatePortalRules {

    private RecCandidatePortalRules() {}

    public static void checkCanInvite(String candidateStatus, String email, boolean liveGrantExists) {
        if ("DO_NOT_CONTACT".equals(candidateStatus)) {
            throw new HandyFlowException("This candidate is marked do-not-contact and cannot be invited", HttpStatus.CONFLICT, "DO_NOT_CONTACT");
        }
        if (email == null || email.isBlank()) {
            throw new HandyFlowException("Add an email address to this candidate before inviting them", HttpStatus.BAD_REQUEST, "EMAIL_REQUIRED");
        }
        if (liveGrantExists) {
            throw new HandyFlowException("This candidate already has a pending or active portal invite", HttpStatus.CONFLICT, "ALREADY_INVITED");
        }
    }

    /** The invite is for one email address: only that address may accept it. */
    public static void checkAcceptingEmail(String inviteEmail, String userEmail) {
        if (inviteEmail == null || userEmail == null || !inviteEmail.equalsIgnoreCase(userEmail.trim())) {
            throw new HandyFlowException("This invite was sent to a different email address", HttpStatus.FORBIDDEN, "INVITE_EMAIL_MISMATCH");
        }
    }

    /** What the candidate sees. Screening scores, notes and the agency's reasons are never shown. */
    public static String statusFor(String stage) {
        if (stage == null) return "In progress";
        return switch (stage) {
            case "APPLIED", "SCREENING", "SHORTLISTED" -> "Under review";
            case "SUBMITTED" -> "Put forward to the employer";
            case "REJECTED" -> "Not progressed";
            case "WITHDRAWN" -> "Withdrawn";
            default -> "In progress";
        };
    }

    public static final long MAX_CV_BYTES = 10L * 1024 * 1024;
    public static final java.util.Set<String> CV_EXTENSIONS = java.util.Set.of("pdf", "doc", "docx");

    /** A candidate may upload a CV as a PDF or Word file, up to 10 MB. */
    public static void checkCvFile(String fileName, long sizeBytes) {
        String ext = fileName == null || !fileName.contains(".") ? "" : fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
        if (!CV_EXTENSIONS.contains(ext)) {
            throw new HandyFlowException("Upload your CV as a PDF or Word file", HttpStatus.BAD_REQUEST, "CV_TYPE");
        }
        if (sizeBytes <= 0) {
            throw new HandyFlowException("That file is empty", HttpStatus.BAD_REQUEST, "FILE_REQUIRED");
        }
        if (sizeBytes > MAX_CV_BYTES) {
            throw new HandyFlowException("The CV must be 10 MB or smaller", HttpStatus.BAD_REQUEST, "CV_TOO_LARGE");
        }
    }
}
