package za.co.handyflow.platform.insurance.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class InsApprovalDtos {
    private InsApprovalDtos() {}

    /** One request. {@code mine} = asked by the signed-in person; {@code canDecide} = they may approve or refuse it now. */
    public record ApprovalResponse(UUID id, UUID policyId, String policyNumber, String insurerName, String lineOfBusiness, String assetReference,
                                   String kind, String status, String summary, BigDecimal baseSum, BigDecimal newSum, LocalDate cancelledDate, String reason,
                                   String requestedName, Instant requestedAt, String decidedName, Instant decidedAt, String decisionNote,
                                   boolean mine, boolean canDecide) {}

    public record Totals(long pending, long awaitingMe) {}

    public record Decision(String note) {}

    /** What happened to a policy change: done, or sent for approval. */
    public record Outcome(InsPolicyResponse policy, boolean pending, String message) {}
}
