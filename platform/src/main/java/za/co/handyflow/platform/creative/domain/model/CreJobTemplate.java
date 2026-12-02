package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** A reusable plan for a kind of job. */
@Entity
@Table(name = "cre_job_templates")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreJobTemplate {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(nullable = false) private String name;
    @Column(name = "job_type") private String jobType;
    private String description;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreJobTemplate create(TenantId tenantId, String name, String jobType, String description, UUID createdBy) {
        CreJobTemplate t = new CreJobTemplate();
        t.tenantId = tenantId;
        t.name = name;
        t.jobType = jobType;
        t.description = description;
        t.createdBy = createdBy;
        t.createdAt = Instant.now();
        t.updatedAt = t.createdAt;
        return t;
    }

    public void update(String name, String jobType, String description) {
        this.name = name;
        this.jobType = jobType;
        this.description = description;
        this.updatedAt = Instant.now();
    }
}
