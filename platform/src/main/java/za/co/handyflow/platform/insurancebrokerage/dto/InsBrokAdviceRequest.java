package za.co.handyflow.platform.insurancebrokerage.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A needs or advice record typed by staff. NEEDS uses needsDiscussed and coverConsidered; ADVICE uses adviceSummary and clientDecision.
 * correctionOfId and correctionNote are set only when this entry corrects an earlier one. Do not record identity numbers.
 */
public record InsBrokAdviceRequest(UUID clientId, String kind, LocalDate occurredOn, UUID policyId, String needsDiscussed, String coverConsidered,
                                   String adviceSummary, String clientDecision, UUID correctionOfId, String correctionNote) {}
