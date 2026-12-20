package za.co.handyflow.platform.insurance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for insurance claims. */
public final class InsClaimDtos {
    private InsClaimDtos() {}

    public record ClaimAssetRequest(String assetSource, UUID assetId, @Size(max = 300) String assetName, @Size(max = 500) String description) {}
    public record ClaimAssetResponse(UUID id, String assetSource, UUID assetId, String assetName, String description) {}

    /** {@code draft = true} saves it as DRAFT (still being put together); otherwise it is REPORTED. */
    public record CreateClaimRequest(@NotNull UUID policyId, @NotBlank String incidentType, @NotNull LocalDate incidentDate, LocalTime incidentTime,
                                     @Size(max = 300) String location, @NotBlank @Size(max = 4000) String description, BigDecimal estimatedLoss,
                                     LocalDate notifyBy, @Size(max = 200) String reporterName, Boolean draft, List<ClaimAssetRequest> assets) {}

    /** Details can be corrected until the claim goes to the insurer; the last five fields can be updated at any time while the claim is open. */
    public record UpdateClaimRequest(String incidentType, LocalDate incidentDate, LocalTime incidentTime, @Size(max = 300) String location,
                                     @Size(max = 4000) String description, BigDecimal estimatedLoss, LocalDate notifyBy,
                                     @Size(max = 200) String assessorName, @Size(max = 200) String assessorContact, BigDecimal repairCost, BigDecimal recoveryAmount,
                                     LocalDate nextActionOn, @Size(max = 300) String nextActionNote) {}

    public record TransitionRequest(@NotBlank String to, @Size(max = 100) String insurerReference, LocalDate submittedOn, BigDecimal submittedAmount,
                                    @Size(max = 200) String assessorName, @Size(max = 200) String assessorContact, LocalDate decisionOn, BigDecimal approvedAmount,
                                    BigDecimal excessAmount, BigDecimal settlementAmount, LocalDate settledOn, BigDecimal repairCost, BigDecimal recoveryAmount,
                                    @Size(max = 1000) String reason, @Size(max = 1000) String note) {}

    public record NoteRequest(@NotBlank @Size(max = 1000) String text) {}

    public record ClaimSummary(UUID id, String claimNumber, String status, String incidentType, LocalDate incidentDate, UUID policyId, String policyNumber,
                               String insurerName, String insurerReference, BigDecimal estimatedLoss, BigDecimal submittedAmount, BigDecimal reserve,
                               String attention, String assetNames) {}

    public record ClaimResponse(UUID id, String claimNumber, String status, List<String> nextStatuses, String incidentType, LocalDate incidentDate, LocalTime incidentTime,
                                String location, String description, String reporterName, BigDecimal estimatedLoss, LocalDate notifyBy, LocalDate nextActionOn,
                                String nextActionNote, String attention, UUID policyId, String policyNumber, String insurerName, String lineOfBusiness,
                                LocalDate policyStart, LocalDate policyExpiry, boolean incidentOutsideTerm, BigDecimal policyExcess, String insurerReference,
                                LocalDate submittedOn, BigDecimal submittedAmount, String assessorName, String assessorContact, LocalDate decisionOn,
                                String decisionReason, BigDecimal approvedAmount, BigDecimal excessAmount, BigDecimal settlementAmount, LocalDate settledOn,
                                BigDecimal repairCost, BigDecimal recoveryAmount, LocalDate closedOn, String closureNotes, BigDecimal reserve,
                                boolean detailsEditable, List<ClaimAssetResponse> assets, Instant createdAt) {}

    public record ClaimEventResponse(UUID id, String eventType, String fromStatus, String toStatus, String summary, String actorName, Instant createdAt) {}

    public record ClaimTotals(long openClaims, BigDecimal openReserve, long needAttention) {}
}
