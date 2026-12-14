package za.co.handyflow.platform.projects.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import za.co.handyflow.platform.projects.domain.model.ProjectClaim;
import za.co.handyflow.platform.projects.domain.model.ProjectContractLine;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for contract lines and progress claims. */
public final class ClaimDtos {
    private ClaimDtos() {}

    /** A bill of quantities as text. {@code commit} false only reads it back so the person can check it first. */
    public record BoqImportRequest(@NotBlank @Size(max = 400000) String text, boolean commit) {}

    public record BoqRowView(int sourceLine, String description, BigDecimal amount) {}

    public record BoqImportResult(List<BoqRowView> rows, List<String> problems, int skippedHeadings, BigDecimal total, boolean imported) {}

    public record ContractLineRequest(@NotBlank @Size(max = 300) String description, @NotNull BigDecimal amount) {}

    public record ContractLineResponse(UUID id, int lineNumber, String description, BigDecimal amount, UUID changeOrderId, BigDecimal claimedToDate) {
        public static ContractLineResponse of(ProjectContractLine l, BigDecimal claimedToDate) {
            return new ContractLineResponse(l.getId(), l.getLineNumber(), l.getDescription(), l.getAmount(), l.getChangeOrderId(), claimedToDate);
        }
    }

    public record CreateClaimRequest(@NotNull LocalDate periodEnd, BigDecimal retentionPct) {}

    public record ClaimLineInput(@NotNull UUID contractLineId, @NotNull BigDecimal cumulativeAmount) {}

    public record UpdateClaimRequest(LocalDate periodEnd, BigDecimal retentionPct, @Size(max = 4000) String notes, @Valid List<ClaimLineInput> lines) {}

    public record ClaimResponse(UUID id, int claimNumber, LocalDate periodEnd, String status, BigDecimal retentionPct,
                                BigDecimal grossToDate, BigDecimal retentionToDate, BigDecimal netToDate, BigDecimal amountDue,
                                String notes, String createdByName, Instant submittedAt, Instant createdAt) {
        public static ClaimResponse of(ProjectClaim c) {
            return new ClaimResponse(c.getId(), c.getClaimNumber(), c.getPeriodEnd(), c.getStatus(), c.getRetentionPct(),
                    c.getGrossToDate(), c.getRetentionToDate(), c.getNetToDate(), c.getAmountDue(),
                    c.getNotes(), c.getCreatedByName(), c.getSubmittedAt(), c.getCreatedAt());
        }
    }

    public record ClaimLineView(UUID contractLineId, int lineNumber, String description, BigDecimal contractAmount,
                                BigDecimal previousCumulative, BigDecimal cumulative, BigDecimal thisPeriod, BigDecimal percentComplete) {}

    public record ClaimDetail(ClaimResponse claim, List<ClaimLineView> lines) {}
}
