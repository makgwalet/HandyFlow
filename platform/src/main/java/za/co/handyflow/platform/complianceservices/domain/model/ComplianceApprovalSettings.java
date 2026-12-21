package za.co.handyflow.platform.complianceservices.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One row per tenant. Off by default, so a sole practitioner can still approve their own work with a written reason. */
@Entity(name = "ComplianceApprovalSettings")
@Table(name = "compliance_approval_settings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ComplianceApprovalSettings {
    @Id
    private UUID id = UUID.randomUUID();
    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;
    @Column(name = "strict_self_approval", nullable = false)
    private boolean strictSelfApproval;
    @Column(name = "updated_by")
    private UUID updatedBy;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version
    private Long version;

    public static ComplianceApprovalSettings blank(TenantId tenantId) {
        ComplianceApprovalSettings s = new ComplianceApprovalSettings();
        s.tenantId = tenantId;
        s.updatedAt = Instant.now();
        return s;
    }

    public void apply(boolean strictSelfApproval, UUID by) {
        this.strictSelfApproval = strictSelfApproval;
        this.updatedBy = by;
        this.updatedAt = Instant.now();
    }
}
