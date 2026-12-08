package za.co.handyflow.platform.fleet.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fleet_trips")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class Trip {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    /** Optimistic lock: two people ending or editing the same trip cannot overwrite each other. */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "guard_id")
    private UUID guardId;

    @Column(name = "driver_name")
    private String driverName;

    /**
     * NEW (chunk 6): the real link to a Driver record. Nullable — historical trips and
     * trips started with only a free-text driverName stay valid; they simply don't count
     * towards any driver's score. Driver-score metrics key off this field, not the name.
     */
    @Column(name = "driver_id")
    private UUID driverId;

    private String purpose;

    @Column(name = "trip_type", nullable = false)
    private String tripType = "BUSINESS";

    @Column(name = "start_location")
    private String startLocation;

    @Column(name = "end_location")
    private String endLocation;

    @Column(name = "start_odometer", nullable = false)
    private Integer startOdometer;

    @Column(name = "end_odometer")
    private Integer endOdometer;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at")
    private Instant endAt;

    @Column(name = "fuel_used_litres", precision = 8, scale = 2)
    private BigDecimal fuelUsedLitres;

    @Column(name = "status", nullable = false)
    private String status = "ACTIVE";

    // NEW: set once a "this trip has been running a long time" notification
    // has fired for it, so FleetNotificationScheduler's periodic check never
    // sends the same alert twice for the same still-open trip. Without this,
    // every scheduler run (see FleetNotificationScheduler) would re-notify
    // for every still-active long trip, every time it runs.
    @Column(name = "long_running_alert_sent", nullable = false)
    private boolean longRunningAlertSent = false;

    private String notes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Original signature, kept so existing callers keep compiling — no driver link. */
    public static Trip create(TenantId tenantId, UUID vehicleId,
                              UUID guardId, String driverName,
                              String purpose, String tripType,
                              String startLocation,
                              Integer startOdometer, Instant startAt) {
        return create(tenantId, vehicleId, guardId, null, driverName, purpose, tripType,
                startLocation, startOdometer, startAt);
    }

    public static Trip create(TenantId tenantId, UUID vehicleId,
                              UUID guardId, UUID driverId, String driverName,
                              String purpose, String tripType,
                              String startLocation,
                              Integer startOdometer, Instant startAt) {
        Trip t = new Trip();
        t.tenantId = tenantId;
        t.vehicleId = vehicleId;
        t.guardId = guardId;
        t.driverId = driverId;
        t.driverName = driverName;
        t.purpose = purpose;
        t.tripType = tripType != null ? tripType : "BUSINESS";
        t.startLocation = startLocation;
        t.startOdometer = startOdometer;
        t.startAt = startAt;
        t.status = "ACTIVE";
        t.createdAt = Instant.now();
        return t;
    }

    public Integer getDistanceKm() {
        if (endOdometer == null) return null;
        return endOdometer - startOdometer;
    }

    public void complete(String endLocation, Integer endOdometer,
                         Instant endAt, BigDecimal fuelUsedLitres, String notes) {
        if (endOdometer != null && endOdometer < this.startOdometer) {
            throw new IllegalArgumentException(
                    "End odometer (" + endOdometer + ") cannot be less than start (" + startOdometer + ")");
        }
        Instant end = TripTimeRules.resolveEnd(this.startAt, endAt, Instant.now());
        this.endLocation = endLocation;
        this.endOdometer = endOdometer;
        this.endAt = end;
        this.fuelUsedLitres = fuelUsedLitres;
        this.notes = notes;
        this.status = "COMPLETED";
    }

    public void cancel() {
        this.status = "CANCELLED";
    }

    public void markLongRunningAlertSent() {
        this.longRunningAlertSent = true;
    }
}