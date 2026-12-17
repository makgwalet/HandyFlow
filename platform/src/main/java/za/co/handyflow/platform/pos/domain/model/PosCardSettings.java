package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Per-business gift card settings (G3). Off until the owner turns it on and supplies the lock numbers; no row means off. */
@Entity
@Table(name = "pos_card_settings")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosCardSettings {

    @Id @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(nullable = false)                       private boolean enabled;
    @Column(name = "lock_failures")                 private Integer lockFailures;
    @Column(name = "lock_minutes")                  private Integer lockMinutes;
    @Column(name = "max_single", precision = 15, scale = 2) private BigDecimal maxSingle;
    @Column(name = "max_daily", precision = 15, scale = 2)  private BigDecimal maxDaily;
    @Column(name = "expiry_months")                 private Integer expiryMonths;
    @Column(name = "updated_by")                    private UUID updatedBy;
    @Column(name = "updated_at", nullable = false)  private Instant updatedAt = Instant.now();

    public static PosCardSettings off(TenantId tenantId) {
        PosCardSettings s = new PosCardSettings();
        s.tenantId = tenantId.getValue();
        return s;
    }

    public void apply(boolean enabled, Integer lockFailures, Integer lockMinutes, BigDecimal maxSingle, BigDecimal maxDaily, Integer expiryMonths, UUID by) {
        this.enabled = enabled; this.lockFailures = lockFailures; this.lockMinutes = lockMinutes;
        this.maxSingle = maxSingle; this.maxDaily = maxDaily; this.expiryMonths = expiryMonths;
        this.updatedBy = by; this.updatedAt = Instant.now();
    }
}
