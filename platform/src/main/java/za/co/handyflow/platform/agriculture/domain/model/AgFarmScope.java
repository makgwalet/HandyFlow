package za.co.handyflow.platform.agriculture.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** Whether a user is restricted to a list of farms. No row means unrestricted. The list itself is {@link AgFarmAccess}. */
@Entity
@Table(name = "ag_farm_scope")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgFarmScope {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private boolean restricted;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static AgFarmScope create(TenantId tenantId, UUID userId, boolean restricted, UUID updatedBy) {
        if (tenantId == null) throw new IllegalArgumentException("tenantId is required");
        if (userId == null) throw new IllegalArgumentException("userId is required");
        AgFarmScope s = new AgFarmScope();
        s.tenantId = tenantId;
        s.userId = userId;
        s.restricted = restricted;
        s.updatedBy = updatedBy;
        s.updatedAt = Instant.now();
        return s;
    }

    public void set(boolean restricted, UUID updatedBy) {
        this.restricted = restricted;
        this.updatedBy = updatedBy;
        this.updatedAt = Instant.now();
    }
}
