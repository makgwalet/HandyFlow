package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One round of changes requested on a job. Written when the job goes back into revision. */
@Entity
@Table(name = "cre_revisions")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreRevision {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false) private UUID jobId;
    @Column(name = "round_number", nullable = false) private int roundNumber;
    private String reason;
    @Column(name = "requested_by") private UUID requestedBy;
    @Column(name = "created_at") private Instant createdAt;
}
