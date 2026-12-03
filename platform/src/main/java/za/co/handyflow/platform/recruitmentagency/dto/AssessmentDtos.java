package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class AssessmentDtos {
    private AssessmentDtos() {}

    /** {@code status} is PENDING or COMPLETED; {@code result} is PASS, FAIL or INCONCLUSIVE and only for a completed one. */
    public record AssessmentRequest(UUID requisitionId, @NotBlank String kind, @NotBlank String title, String provider, LocalDate assessedOn,
                                    @NotBlank String status, String result, BigDecimal score, BigDecimal maxScore, String notes) {}

    public record AssessmentResponse(UUID id, UUID candidateId, UUID requisitionId, String roleTitle, String kind, String title, String provider,
                                     LocalDate assessedOn, String status, String result, BigDecimal score, BigDecimal maxScore, Integer percent,
                                     String notes, boolean hasFile, String fileName, String recordedByName, Instant createdAt) {}
}
