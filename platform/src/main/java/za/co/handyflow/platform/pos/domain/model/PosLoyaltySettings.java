package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** Per-business loyalty switch (L1). No row means off. Earn and redeem rules arrive with L2 and L3. */
@Entity
@Table(name = "pos_loyalty_settings")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosLoyaltySettings {

    @Id @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(nullable = false)                       private boolean enabled;
    @Column(name = "earn_rate", precision = 10, scale = 4) private java.math.BigDecimal earnRate;
    @Column(name = "updated_by")                    private UUID updatedBy;
    @Column(name = "updated_at", nullable = false)  private Instant updatedAt = Instant.now();

    public static PosLoyaltySettings off(TenantId tenantId) { PosLoyaltySettings s = new PosLoyaltySettings(); s.tenantId = tenantId.getValue(); return s; }

    public void apply(boolean enabled, UUID by) { this.enabled = enabled; this.updatedBy = by; this.updatedAt = Instant.now(); }

    /** Points per rand of qualifying spend. Null means no earning. */
    public void setEarnRate(java.math.BigDecimal rate) { this.earnRate = rate; }
}
