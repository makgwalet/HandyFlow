package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/** One order line in a claim: complete in total as claimed, and as certified. */
@Entity
@Table(name = "project_subcontract_claim_lines")
@Getter
@NoArgsConstructor
public class SubcontractClaimLine {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "claim_id", nullable = false) UUID claimId;
    @Column(name = "order_line_id", nullable = false) UUID orderLineId;
    @Column(name = "claimed_cumulative", nullable = false) BigDecimal claimedCumulative = BigDecimal.ZERO;
    @Column(name = "certified_cumulative", nullable = false) BigDecimal certifiedCumulative = BigDecimal.ZERO;

    public static SubcontractClaimLine create(UUID tenantId, UUID claimId, UUID orderLineId, BigDecimal claimed, BigDecimal certified) {
        SubcontractClaimLine l = new SubcontractClaimLine();
        l.id = UUID.randomUUID(); l.tenantId = tenantId; l.claimId = claimId; l.orderLineId = orderLineId;
        l.claimedCumulative = claimed; l.certifiedCumulative = certified;
        return l;
    }

    public void set(BigDecimal claimed, BigDecimal certified) { this.claimedCumulative = claimed; this.certifiedCumulative = certified; }
}
