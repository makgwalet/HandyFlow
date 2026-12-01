package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A request to change what was agreed: extra work, with the extra price (excluding VAT) and hours. */
@Entity
@Table(name = "cre_scope_changes")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreScopeChange {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false) private UUID jobId;
    @Column(nullable = false) private String title;
    private String description;
    @Column(name = "extra_amount", nullable = false, precision = 12, scale = 2) private BigDecimal extraAmount;
    @Column(name = "extra_hours", precision = 7, scale = 2) private BigDecimal extraHours;
    @Column(nullable = false) private String status = "PROPOSED";
    @Column(name = "decision_note") private String decisionNote;
    @Column(name = "decided_by") private UUID decidedBy;
    @Column(name = "decided_at") private Instant decidedAt;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreScopeChange create(TenantId tenantId, UUID jobId, String title, String description, BigDecimal extraAmount, BigDecimal extraHours, UUID createdBy) {
        CreScopeChange c = new CreScopeChange();
        c.tenantId = tenantId;
        c.jobId = jobId;
        c.title = title;
        c.description = description;
        c.extraAmount = extraAmount;
        c.extraHours = extraHours;
        c.createdBy = createdBy;
        c.createdAt = Instant.now();
        c.updatedAt = c.createdAt;
        return c;
    }

    public void decide(String newStatus, String note, UUID by) {
        this.status = newStatus;
        this.decisionNote = note;
        this.decidedBy = by;
        this.decidedAt = Instant.now();
        this.updatedAt = this.decidedAt;
    }
}
