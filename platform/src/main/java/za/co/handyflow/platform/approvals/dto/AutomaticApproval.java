package za.co.handyflow.platform.approvals.dto;

/**
 * A kind of document for which the engine asks nobody to approve.
 *
 * @param always true: always. False: only when no rule fits, for example below the amount of the rule
 */
public record AutomaticApproval(String module, String entityType, String label, boolean always) {}
