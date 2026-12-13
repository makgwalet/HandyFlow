package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/** How much of one contract line is complete in total, as at one claim. */
@Entity
@Table(name = "project_claim_lines")
@Getter
@NoArgsConstructor
public class ProjectClaimLine {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "claim_id", nullable = false) UUID claimId;
    @Column(name = "contract_line_id", nullable = false) UUID contractLineId;
    @Column(name = "cumulative_amount", nullable = false) BigDecimal cumulativeAmount = BigDecimal.ZERO;

    public static ProjectClaimLine create(UUID tenantId, UUID claimId, UUID contractLineId, BigDecimal cumulative) {
        ProjectClaimLine l = new ProjectClaimLine();
        l.id = UUID.randomUUID(); l.tenantId = tenantId; l.claimId = claimId; l.contractLineId = contractLineId;
        l.cumulativeAmount = cumulative == null ? BigDecimal.ZERO : cumulative;
        return l;
    }

    public void set(BigDecimal cumulative) { this.cumulativeAmount = cumulative; }
}
