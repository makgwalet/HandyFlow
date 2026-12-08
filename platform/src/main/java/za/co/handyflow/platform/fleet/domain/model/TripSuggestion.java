package za.co.handyflow.platform.fleet.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** A trip worked out from tracker data, waiting for the office to confirm it (as Business, Private or Commute) or dismiss it. */
@Entity
@Table(name = "fleet_trip_suggestions")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class TripSuggestion {
    public static final String PENDING = "PENDING", CONFIRMED = "CONFIRMED", DISMISSED = "DISMISSED";

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    /** The vehicle's assigned driver when the trip was worked out; the office can change it when confirming. */
    @Column(name = "driver_id")
    private UUID driverId;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;
    @Column(name = "end_at", nullable = false)
    private Instant endAt;
    @Column(name = "start_latitude", nullable = false)
    private double startLatitude;
    @Column(name = "start_longitude", nullable = false)
    private double startLongitude;
    @Column(name = "end_latitude", nullable = false)
    private double endLatitude;
    @Column(name = "end_longitude", nullable = false)
    private double endLongitude;
    @Column(name = "start_odometer", nullable = false)
    private int startOdometer;
    @Column(name = "end_odometer", nullable = false)
    private int endOdometer;
    @Column(name = "distance_km", nullable = false)
    private int distanceKm;

    @Column(nullable = false, length = 20)
    private String status = PENDING;

    @Column(name = "trip_id")
    private UUID tripId;
    @Column(name = "decided_by")
    private UUID decidedBy;
    @Column(name = "decided_at")
    private Instant decidedAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public static TripSuggestion of(TenantId tenantId, UUID vehicleId, UUID driverId, TripDerivationRules.Segment s) {
        TripSuggestion t = new TripSuggestion();
        t.tenantId = tenantId; t.vehicleId = vehicleId; t.driverId = driverId;
        t.startAt = s.start(); t.endAt = s.end();
        t.startLatitude = s.startLat(); t.startLongitude = s.startLng(); t.endLatitude = s.endLat(); t.endLongitude = s.endLng();
        t.startOdometer = s.startOdometer(); t.endOdometer = s.endOdometer(); t.distanceKm = s.distanceKm();
        t.createdAt = Instant.now();
        return t;
    }

    public boolean isPending() { return PENDING.equals(status); }

    public void confirm(UUID tripId, UUID userId) {
        requirePending();
        this.status = CONFIRMED; this.tripId = tripId; this.decidedBy = userId; this.decidedAt = Instant.now();
    }

    public void dismiss(UUID userId) {
        requirePending();
        this.status = DISMISSED; this.decidedBy = userId; this.decidedAt = Instant.now();
    }

    private void requirePending() {
        if (!isPending()) throw new IllegalStateException("This suggested trip has already been " + status.toLowerCase() + ".");
    }
}
