package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PayCorrectionDtos {
    private PayCorrectionDtos() {}

    public record Instalment(UUID id, int sequence, BigDecimal amount, String status, UUID runId, String runNumber, String runStatus, Instant appliedAt) {}

    public record Correction(UUID id, String number, UUID clientId, String clientName, UUID employeeId, String employeeName,
                             String kind, BigDecimal totalAmount, int instalmentCount, String reason, boolean agreementOnFile,
                             String status, Instant raisedAt, String raisedByName, String decidedByName, Instant decidedAt, String decisionNote,
                             List<String> warnings, List<Instalment> instalments) {}

    public record CandidateRun(UUID runId, String runNumber, LocalDate periodStart, LocalDate periodEnd, LocalDate payDate) {}

    public record RaiseRequest(@NotNull UUID employeeId, @NotBlank String kind, @NotNull @DecimalMin("0.01") BigDecimal amount,
                               @Min(1) @Max(12) int instalments, @NotBlank @Size(max = 500) String reason, boolean agreementOnFile) {}

    public record NoteRequest(@NotBlank @Size(max = 500) String note) {}

    public record ApproveRequest(@Size(max = 500) String note) {}

    public record ApplyRequest(@NotNull UUID runId) {}
}
