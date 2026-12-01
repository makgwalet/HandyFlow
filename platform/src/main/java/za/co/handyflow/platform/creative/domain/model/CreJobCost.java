package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A cost of a job that is not the team's time: a freelancer, stock images, printing, a fee. Amount excludes VAT. */
@Entity
@Table(name = "cre_job_costs")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreJobCost {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false) private UUID jobId;
    @Column(nullable = false) private String description;
    private String supplier;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal amount;
    @Column(name = "cost_date", nullable = false) private LocalDate costDate;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreJobCost create(TenantId tenantId, UUID jobId, String description, String supplier, BigDecimal amount, LocalDate costDate, UUID createdBy) {
        CreJobCost c = new CreJobCost();
        c.tenantId = tenantId;
        c.jobId = jobId;
        c.description = description;
        c.supplier = supplier;
        c.amount = amount;
        c.costDate = costDate;
        c.createdBy = createdBy;
        c.createdAt = Instant.now();
        c.updatedAt = c.createdAt;
        return c;
    }

    public void update(String description, String supplier, BigDecimal amount, LocalDate costDate) {
        this.description = description;
        this.supplier = supplier;
        this.amount = amount;
        this.costDate = costDate;
        this.updatedAt = Instant.now();
    }
}
