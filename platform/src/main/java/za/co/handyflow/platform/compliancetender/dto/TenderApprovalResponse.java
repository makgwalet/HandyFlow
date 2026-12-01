package za.co.handyflow.platform.compliancetender.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Where a tender stands on its approvals. {@code state} per step is NONE, APPROVED, REJECTED or INVALIDATED; only APPROVED counts. {@code readyToSubmit} is about
 * approvals alone (the requirement and package checks are separate); it is false while any applicable step is not APPROVED.
 */
public record TenderApprovalResponse(UUID tenderId, boolean required, boolean pricingRequired, boolean approvalsComplete, List<Step> steps, List<String> blockers) {

    public record Step(String stage, String label, String role, String authority, boolean applicable, String state, UUID approvalId, UUID decidedBy,
                       Instant decidedAt, String note, String invalidatedReason, List<Entry> history) {}

    public record Entry(UUID id, String status, UUID decidedBy, Instant decidedAt, String note, Instant invalidatedAt, String invalidatedReason) {}
}
