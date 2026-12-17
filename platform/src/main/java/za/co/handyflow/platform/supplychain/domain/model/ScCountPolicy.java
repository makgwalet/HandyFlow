package za.co.handyflow.platform.supplychain.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** SC2. A business's count settings. No row means the defaults in StockCountRules (R500, 3 counts). */
@Entity
@Table(name = "sc_count_policy")
@Getter
@NoArgsConstructor
public class ScCountPolicy {

    @Id @Column(name = "tenant_id") UUID tenantId;
    @Column(name = "variance_threshold", nullable = false, precision = 15, scale = 2) BigDecimal varianceThreshold = new BigDecimal("500.00");
    @Column(name = "repeat_counts", nullable = false) int repeatCounts = 3;
    @Column(name = "updated_by") UUID updatedBy;
    @Column(name = "updated_by_name") String updatedByName;
    @Column(name = "updated_at", nullable = false) Instant updatedAt = Instant.now();

    public static ScCountPolicy create(UUID tenantId) {
        ScCountPolicy p = new ScCountPolicy();
        p.tenantId = tenantId;
        return p;
    }

    public void update(BigDecimal threshold, Integer repeatCounts, UUID by, String byName) {
        if (threshold != null) {
            if (threshold.signum() < 0) throw new IllegalArgumentException("The threshold cannot be below zero");
            this.varianceThreshold = threshold;
        }
        if (repeatCounts != null) {
            if (repeatCounts < 1) throw new IllegalArgumentException("Repeated variance needs at least 1 count");
            this.repeatCounts = repeatCounts;
        }
        this.updatedBy = by; this.updatedByName = byName; this.updatedAt = Instant.now();
    }
}
