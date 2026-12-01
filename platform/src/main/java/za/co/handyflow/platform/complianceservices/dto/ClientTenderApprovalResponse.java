package za.co.handyflow.platform.complianceservices.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Where a client tender stands on the client's approval, as the practice sees it. {@code state}: NONE, APPROVED, REJECTED or INVALIDATED. */
public record ClientTenderApprovalResponse(UUID clientTenderId, boolean required, String state, String decidedByName, Instant decidedAt, String note,
                                           String invalidatedReason, List<String> blockers, List<Entry> history) {

    public record Entry(UUID id, String status, String decidedByName, String decidedByEmail, Instant decidedAt, String note, Instant invalidatedAt, String invalidatedReason) {}
}
