package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Hours or days a freelancer worked. It costs nothing until approved; approving fixes the rate and exchange rate it is costed at. */
@Entity
@Table(name = "cre_freelancer_entries")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreFreelancerEntry {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false, updatable = false))
    private TenantId tenantId;

    @Column(name = "freelancer_id", nullable = false, updatable = false) private UUID freelancerId;
    @Column(name = "job_id", nullable = false, updatable = false) private UUID jobId;
    @Column(name = "work_date", nullable = false) private LocalDate workDate;
    @Column(nullable = false, precision = 7, scale = 2) private BigDecimal units;
    private String description;
    @Column(nullable = false) private boolean billable = true;
    @Column(nullable = false) private boolean approved;
    @Column(name = "approved_by") private UUID approvedBy;
    @Column(name = "approved_at") private Instant approvedAt;
    @Column(name = "approved_rate", precision = 12, scale = 2) private BigDecimal approvedRate;
    @Column(name = "approved_fx", precision = 14, scale = 6) private BigDecimal approvedFx;
    @Column(name = "created_by", updatable = false) private UUID createdBy;
    @Column(name = "created_at", updatable = false) private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreFreelancerEntry create(TenantId tenantId, UUID freelancerId, UUID jobId, LocalDate workDate, BigDecimal units, String description,
                                            boolean billable, UUID createdBy) {
        CreFreelancerEntry e = new CreFreelancerEntry();
        e.tenantId = tenantId;
        e.freelancerId = freelancerId;
        e.jobId = jobId;
        e.createdBy = createdBy;
        e.createdAt = Instant.now();
        e.update(workDate, units, description, billable);
        return e;
    }

    public void update(LocalDate workDate, BigDecimal units, String description, boolean billable) {
        this.workDate = workDate;
        this.units = units;
        this.description = description;
        this.billable = billable;
        this.updatedAt = Instant.now();
    }

    public void approve(UUID by, BigDecimal rate, BigDecimal fx) {
        this.approved = true;
        this.approvedBy = by;
        this.approvedAt = Instant.now();
        this.approvedRate = rate;
        this.approvedFx = fx;
        this.updatedAt = Instant.now();
    }

    public void reopen() {
        this.approved = false;
        this.approvedBy = null;
        this.approvedAt = null;
        this.approvedRate = null;
        this.approvedFx = null;
        this.updatedAt = Instant.now();
    }
}
