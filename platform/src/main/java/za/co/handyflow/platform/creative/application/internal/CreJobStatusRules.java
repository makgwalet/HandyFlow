package za.co.handyflow.platform.creative.application.internal;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Which status changes a creative job allows. Pure, no I/O.
 * <p>
 * BRIEFING -> IN_PROGRESS -> AWAITING_APPROVAL -> APPROVED -> DELIVERED, with IN_REVISION as the way back from AWAITING_APPROVAL or APPROVED, and CANCELLED
 * from any live status. DELIVERED, INVOICED and CANCELLED are end states for staff actions (INVOICED is set by invoicing, not by an action here).
 */
public final class CreJobStatusRules {

    private CreJobStatusRules() {}

    public record Step(Set<String> from, String to) {}

    private static final Map<String, Step> ACTIONS = Map.of(
            "START",   new Step(Set.of("BRIEFING", "IN_REVISION"), "IN_PROGRESS"),
            "SEND",    new Step(Set.of("IN_PROGRESS"), "AWAITING_APPROVAL"),
            "REVISE",  new Step(Set.of("AWAITING_APPROVAL", "APPROVED"), "IN_REVISION"),
            "APPROVE", new Step(Set.of("AWAITING_APPROVAL"), "APPROVED"),
            "DELIVER", new Step(Set.of("APPROVED"), "DELIVERED"),
            "CANCEL",  new Step(Set.of("BRIEFING", "IN_PROGRESS", "AWAITING_APPROVAL", "IN_REVISION", "APPROVED"), "CANCELLED"));

    /** Statuses in which a new proof version may be uploaded; uploading moves the job to AWAITING_APPROVAL. */
    private static final Set<String> PROOF_UPLOAD = Set.of("BRIEFING", "IN_PROGRESS", "AWAITING_APPROVAL", "IN_REVISION", "APPROVED");

    /** The step for an action name, or null when the action is not known. */
    public static Step step(String action) {
        return action == null ? null : ACTIONS.get(action.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean allowed(String currentStatus, Step step) {
        return step != null && step.from().contains(currentStatus);
    }

    public static boolean canReceiveProof(String currentStatus) {
        return PROOF_UPLOAD.contains(currentStatus);
    }
}
