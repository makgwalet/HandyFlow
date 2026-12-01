package za.co.handyflow.platform.complianceservices.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * The client's approval of a client tender (decision 3 of 2026-12-01). Pure rules: given the facts they judge them, so they are tested without a database.
 * The client's authorised representative approves what is about to be submitted on their behalf; a high readiness score can never stand in for that. The
 * approval covers a fingerprint of the tender's details, requirements, key personnel and pricing, and ends the moment any of them changes.
 */
public final class ClientTenderApprovalRules {

    private ClientTenderApprovalRules() {}

    public enum State { NONE, APPROVED, REJECTED, INVALIDATED }

    public static final int MIN_REASON_LENGTH = 10;

    /** The client is asked once the practice has finished its own review: earlier than that the work is still moving under them. */
    public static final Set<String> APPROVABLE_STATUSES = Set.of("INTERNAL_REVIEW", "READY_TO_SUBMIT");

    public static final String INVALIDATION_REASON = "The tender details, requirements, key personnel or pricing changed after the client approved.";

    /** Order-independent hash, so reordering rows in a query never looks like a change. 24 hex characters is plenty to notice one. */
    public static String fingerprint(Collection<String> lines) {
        List<String> sorted = new ArrayList<>(lines);
        sorted.sort(String::compareTo);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String l : sorted) { md.update(l.getBytes(StandardCharsets.UTF_8)); md.update((byte) '\n'); }
            StringBuilder sb = new StringBuilder();
            byte[] d = md.digest();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Null when the person may decide; otherwise the reason in plain words. */
    public static String decisionProblem(boolean authorisedRepresentative, String tenderStatus, boolean approvalRequired) {
        if (!authorisedRepresentative) return "Only the authorised representative of this client can approve or reject a tender. Ask the practice to name you.";
        if (!approvalRequired) return "This tender does not need the client's approval.";
        if (!APPROVABLE_STATUSES.contains(tenderStatus)) {
            return "This tender is not ready for your approval yet. You will be able to approve it once the practice has finished its review.";
        }
        return null;
    }

    public static String rejectionProblem(String reason) {
        return reason != null && reason.trim().length() >= MIN_REASON_LENGTH ? null : "Give a reason of at least " + MIN_REASON_LENGTH + " characters so the practice knows what to change.";
    }

    /** What stops the tender being submitted for want of the client's approval. Not overridable. */
    public static List<String> blockers(boolean approvalRequired, State state) {
        List<String> out = new ArrayList<>();
        if (!approvalRequired || state == State.APPROVED) return out;
        switch (state) {
            case NONE -> out.add("The client's authorised representative has not approved this tender yet.");
            case REJECTED -> out.add("The client rejected this tender. Fix what they raised, then they must approve it again.");
            default -> out.add("The client's approval no longer applies because the tender changed after they approved it. They must approve it again.");
        }
        return out;
    }
}
