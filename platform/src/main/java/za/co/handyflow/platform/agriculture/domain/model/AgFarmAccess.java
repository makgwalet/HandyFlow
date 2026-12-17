package za.co.handyflow.platform.agriculture.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One farm a restricted user may use. Only read while the user's {@link AgFarmScope} says restricted. */
@Entity
@Table(name = "ag_farm_access")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgFarmAccess {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "farm_id", nullable = false)
    private UUID farmId;

    @Column(name = "granted_by")
    private UUID grantedBy;

    @Column(name = "granted_at", nullable = false, updatable = false)
    private Instant grantedAt;

    public static AgFarmAccess create(TenantId tenantId, UUID userId, UUID farmId, UUID grantedBy) {
        if (tenantId == null) throw new IllegalArgumentException("tenantId is required");
        if (userId == null) throw new IllegalArgumentException("userId is required");
        if (farmId == null) throw new IllegalArgumentException("farmId is required");
        AgFarmAccess a = new AgFarmAccess();
        a.tenantId = tenantId;
        a.userId = userId;
        a.farmId = farmId;
        a.grantedBy = grantedBy;
        a.grantedAt = Instant.now();
        return a;
    }
}
