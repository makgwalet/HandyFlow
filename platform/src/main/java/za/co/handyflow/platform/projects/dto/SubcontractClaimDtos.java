package za.co.handyflow.platform.projects.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import za.co.handyflow.platform.projects.domain.model.SubcontractClaim;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for subcontractor claims. */
public final class SubcontractClaimDtos {
    private SubcontractClaimDtos() {}

    public record StartRequest(@NotNull UUID orderId, @NotNull LocalDate periodEnd) {}

    public record LineRequest(@NotNull UUID orderLineId, @NotNull BigDecimal claimedCumulative, @NotNull BigDecimal certifiedCumulative) {}

    public record ContraRequest(@NotNull @Size(max = 300) String description, @NotNull BigDecimal amount) {}

    /** {@code contraCharges} null leaves the existing ones; an empty list clears them. */
    public record UpdateRequest(@NotNull LocalDate periodEnd, @Size(max = 2000) String notes, @NotNull @Valid List<LineRequest> lines,
                                @Valid List<ContraRequest> contraCharges) {}

    public record ContraView(UUID id, String description, BigDecimal amount) {}

    public record CertifyRequest(@Size(max = 1000) String overrideReason) {}

    public record BillRequest(BigDecimal vatAmount, LocalDate billDate, LocalDate dueDate) {}

    public record ClaimResponse(UUID id, UUID orderId, String orderLabel, String supplierName, int claimNumber, String label, LocalDate periodEnd,
                                String status, BigDecimal claimedGross, BigDecimal gross, BigDecimal retention, BigDecimal net, BigDecimal due,
                                BigDecimal previousNet, BigDecimal contra, BigDecimal payable, BigDecimal vatAmount, UUID billId, String billNumber, String notes,
                                String complianceOverrideReason, String certifiedByName, Instant certifiedAt, Instant createdAt) {
        public static ClaimResponse of(SubcontractClaim c, String orderLabel, String supplierName) {
            return new ClaimResponse(c.getId(), c.getOrderId(), orderLabel, supplierName, c.getClaimNumber(), orderLabel + "-C" + c.getClaimNumber(),
                    c.getPeriodEnd(), c.getStatus(), c.getClaimedGross(), c.getGross(), c.getRetention(), c.getNet(), c.getDue(), c.getPreviousNet(),
                    c.getContra(), za.co.handyflow.platform.projects.application.internal.SubcontractClaimRules.payable(c.getDue(), c.getContra()),
                    c.getVatAmount(), c.getBillId(), c.getBillNumber(), c.getNotes(), c.getComplianceOverrideReason(), c.getCertifiedByName(),
                    c.getCertifiedAt(), c.getCreatedAt());
        }
    }

    public record LineView(UUID orderLineId, int lineNumber, String description, BigDecimal orderAmount, BigDecimal previousCertified,
                           BigDecimal claimedCumulative, BigDecimal certifiedCumulative) {}

    public record ClaimDetail(ClaimResponse claim, List<LineView> lines, List<ContraView> contraCharges, SubcontractDtos.ComplianceView compliance) {}
}
