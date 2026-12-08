package za.co.handyflow.platform.fleet.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One manual correction of a vehicle's odometer. Never edited or deleted: it is the audit trail. */
@Entity
@Table(name = "fleet_odometer_corrections")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class OdometerCorrection {
    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    @Column(name = "previous_odometer", nullable = false)
    private int previousOdometer;

    @Column(name = "corrected_odometer", nullable = false)
    private int correctedOdometer;

    @Column(nullable = false, length = 1000)
    private String reason;

    @Column(name = "corrected_by")
    private UUID correctedBy;

    @Column(name = "corrected_at", nullable = false)
    private Instant correctedAt;

    public static OdometerCorrection record(TenantId tenantId, UUID vehicleId, int previous, int corrected, String reason, UUID by) {
        OdometerCorrection c = new OdometerCorrection();
        c.tenantId = tenantId;
        c.vehicleId = vehicleId;
        c.previousOdometer = previous;
        c.correctedOdometer = corrected;
        c.reason = reason.trim();
        c.correctedBy = by;
        c.correctedAt = Instant.now();
        return c;
    }
}
