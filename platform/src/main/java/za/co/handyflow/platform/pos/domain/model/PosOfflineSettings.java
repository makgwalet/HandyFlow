package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Per-business offline selling settings (O2). Off until the owner turns it on and supplies every limit; no row means off. There are no default numbers. */
@Entity
@Table(name = "pos_offline_settings")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosOfflineSettings {

    @Id @Column(name = "tenant_id", nullable = false) private UUID tenantId;

    @Column(nullable = false)                                       private boolean enabled;
    @Column(name = "max_sale_value", precision = 15, scale = 2)     private BigDecimal maxSaleValue;
    @Column(name = "max_total_value", precision = 15, scale = 2)    private BigDecimal maxTotalValue;
    @Column(name = "max_sales")                                     private Integer maxSales;
    @Column(name = "max_snapshot_age_hours")                        private Integer maxSnapshotAgeHours;
    @Column(name = "price_tolerance_pct", precision = 5, scale = 2) private BigDecimal priceTolerancePct;
    @Column(name = "max_clock_skew_minutes")                        private Integer maxClockSkewMinutes;
    @Column(name = "updated_by")                                    private UUID updatedBy;
    @Column(name = "updated_at", nullable = false)                  private Instant updatedAt = Instant.now();

    public static PosOfflineSettings off(TenantId tenantId) {
        PosOfflineSettings s = new PosOfflineSettings();
        s.tenantId = tenantId.getValue();
        return s;
    }

    public void apply(boolean enabled, BigDecimal maxSaleValue, BigDecimal maxTotalValue, Integer maxSales, Integer maxSnapshotAgeHours,
                      BigDecimal priceTolerancePct, Integer maxClockSkewMinutes, UUID by) {
        this.enabled = enabled; this.maxSaleValue = maxSaleValue; this.maxTotalValue = maxTotalValue; this.maxSales = maxSales;
        this.maxSnapshotAgeHours = maxSnapshotAgeHours; this.priceTolerancePct = priceTolerancePct; this.maxClockSkewMinutes = maxClockSkewMinutes;
        this.updatedBy = by; this.updatedAt = Instant.now();
    }
}
