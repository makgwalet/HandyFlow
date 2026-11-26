package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.payrollbureau.domain.rules.CorrectionRules;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "pay_correction_instalments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayCorrectionInstalment {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "correction_id", nullable = false) private UUID correctionId;
    @Column(name = "sequence", nullable = false) private int sequence;
    @Column(name = "amount", nullable = false, precision = 15, scale = 2) private BigDecimal amount;
    @Column(name = "status", nullable = false) private String status = CorrectionRules.PLANNED;
    @Column(name = "pay_run_id") private UUID payRunId;
    @Column(name = "applied_at") private Instant appliedAt;
    @Column(name = "applied_by") private UUID appliedBy;
    @Version private Long version;

    public static PayCorrectionInstalment planned(UUID tenantId, UUID correctionId, int sequence, BigDecimal amount) {
        PayCorrectionInstalment i = new PayCorrectionInstalment();
        i.tenantId = tenantId; i.correctionId = correctionId; i.sequence = sequence; i.amount = amount;
        return i;
    }

    public void apply(UUID runId, UUID by) { status = CorrectionRules.APPLIED; payRunId = runId; appliedAt = Instant.now(); appliedBy = by; }
    public void release() { status = CorrectionRules.PLANNED; payRunId = null; appliedAt = null; appliedBy = null; }
}
