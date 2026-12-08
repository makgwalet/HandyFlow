package za.co.handyflow.platform.fleet.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "fleet_vehicles")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class Vehicle {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "customer_id")
    private UUID customerId;

    @Column(nullable = false)
    private String registration;

    @Column(nullable = false)
    private String make;

    @Column(nullable = false)
    private String model;

    private Integer year;
    private String colour;

    /** VIN / chassis number. Unique per tenant among live (non-deleted) vehicles. */
    private String vin;

    // ── NEW: identity ────────────────────────────────────────────────────

    /** Engine number as stamped on the block / shown on the registration certificate. Unique per tenant. */
    @Column(name = "engine_number", length = 50)
    private String engineNumber;

    @Column(length = 100)
    private String variant;

    @Column(name = "body_type", length = 50)
    private String bodyType;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Transmission transmission;

    @Enumerated(EnumType.STRING)
    @Column(name = "drive_type", length = 20)
    private DriveType driveType;

    @Column(name = "axle_count")
    private Integer axleCount;

    /** Gross vehicle mass, kg. */
    @Column(name = "gvm_kg")
    private Integer gvmKg;

    /** Unladen mass, kg. */
    @Column(name = "tare_kg")
    private Integer tareKg;

    @Column(name = "payload_kg")
    private Integer payloadKg;

    /** Gross combination mass (vehicle + trailer), kg. */
    @Column(name = "gcm_kg")
    private Integer gcmKg;

    @Column(name = "engine_hours", nullable = false, precision = 10, scale = 1)
    private BigDecimal engineHours = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "acquisition_method", length = 20)
    private AcquisitionMethod acquisitionMethod;

    @Column(name = "current_book_value", precision = 15, scale = 2)
    private BigDecimal currentBookValue;

    @Column(name = "current_estimated_value", precision = 15, scale = 2)
    private BigDecimal currentEstimatedValue;

    /** Date the book / estimated values above were assessed — a value without a date is meaningless. */
    @Column(name = "valued_at")
    private LocalDate valuedAt;

    @Column(name = "vehicle_type", nullable = false)
    private String vehicleType;

    // FIX: was a raw String, set unconditionally by updateStatus(String) with
    // zero transition validation — see VehicleStatus's Javadoc for the full
    // rationale. Same fix as earthmoving's AssetStatus.
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VehicleStatus status = VehicleStatus.AVAILABLE;

    /**
     * NEW (chunk 5): lifecycle of the vehicle as an asset (ACTIVE, STOLEN, SOLD, WRITTEN_OFF, ...),
     * kept beside — not replacing — the operational {@link #status}. See VehicleLifecycleStatus.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private VehicleLifecycleStatus lifecycleStatus = VehicleLifecycleStatus.ACTIVE;

    @Column(name = "fuel_type", nullable = false)
    private String fuelType = "DIESEL";

    @Column(name = "licence_disc_expiry")
    private LocalDate licenceDiscExpiry;

    @Column(name = "roadworthy_expiry")
    private LocalDate roadworthyExpiry;

    @Column(name = "insurance_expiry")
    private LocalDate insuranceExpiry;

    @Column(name = "current_odometer", nullable = false)
    private Integer currentOdometer = 0;

    @Column(name = "last_service_km", nullable = false)
    private Integer lastServiceKm = 0;

    // NEW: without this, isDueForService()'s day-based check had nothing to
    // compare serviceIntervalDays against — the "time-based interval"
    // feature was accepted on the create form and stored, but structurally
    // could never actually trigger. See recordService() for where this gets set.
    @Column(name = "last_service_date")
    private LocalDate lastServiceDate;

    @Column(name = "service_interval_km", nullable = false)
    private Integer serviceIntervalKm = 10000;

    @Column(name = "service_interval_days")
    private Integer serviceIntervalDays;

    @Column(name = "tank_capacity_litres", precision = 8, scale = 2)
    private BigDecimal tankCapacityLitres;

    @Column(name = "daily_rate", precision = 15, scale = 2)
    private BigDecimal dailyRate;

    @Column(name = "assigned_driver_name")
    private String assignedDriverName;

    // NEW: the real link to a Driver record. assignedDriverName is kept as
    // a free-text fallback for display and for cases with no linked driver
    // yet (e.g. historical data, or a temporary/contract driver not worth
    // registering as a full Driver record) — this field is what actually
    // enables driver-side compliance tracking and notifications once set.
    @Column(name = "assigned_driver_id")
    private UUID assignedDriverId;

    private String notes;

    /** Doubles as the "acquisition date" in the API. */
    @Column(name = "purchase_date")
    private LocalDate purchaseDate;

    @Column(name = "purchase_price", precision = 15, scale = 2)
    private BigDecimal purchasePrice;

    @Column(name = "photo_url")
    private String photoUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "deleted_by")
    private UUID deletedBy;

    @Version
    private Long version;

    // ── Factory ───────────────────────────────────────────────────────────
    // Signature deliberately unchanged so existing callers/tests keep compiling.
    // The new identity fields are applied afterwards via updateIdentity().

    public static Vehicle create(TenantId tenantId,
                                 String registration,
                                 String make, String model, Integer year,
                                 String colour, String vin,
                                 String vehicleType, String fuelType,
                                 LocalDate licenceDiscExpiry,
                                 LocalDate roadworthyExpiry,
                                 LocalDate insuranceExpiry,
                                 BigDecimal dailyRate,
                                 BigDecimal tankCapacityLitres,
                                 Integer serviceIntervalKm,
                                 Integer serviceIntervalDays,
                                 String assignedDriverName,
                                 String notes) {
        Vehicle v = new Vehicle();
        v.tenantId = tenantId;
        v.registration = registration.toUpperCase().trim();
        v.make = make;
        v.model = model;
        v.year = year;
        v.colour = colour;
        v.vin = vin;
        v.vehicleType = vehicleType;
        v.fuelType = fuelType != null ? fuelType : "DIESEL";
        v.licenceDiscExpiry = licenceDiscExpiry;
        v.roadworthyExpiry = roadworthyExpiry;
        v.insuranceExpiry = insuranceExpiry;
        v.dailyRate = dailyRate;
        v.tankCapacityLitres = tankCapacityLitres;
        v.serviceIntervalKm = serviceIntervalKm != null ? serviceIntervalKm : 10000;
        v.serviceIntervalDays = serviceIntervalDays;
        v.assignedDriverName = assignedDriverName;
        v.notes = notes;
        v.status = VehicleStatus.AVAILABLE;
        v.lifecycleStatus = VehicleLifecycleStatus.ACTIVE;
        v.currentOdometer = 0;
        v.lastServiceKm = 0;
        v.engineHours = BigDecimal.ZERO;
        v.createdAt = Instant.now();
        v.updatedAt = Instant.now();
        return v;
    }

    // ── Details / identity ───────────────────────────────────────────────

    /** Edits the descriptive and compliance-date fields. Status, odometer and driver have their own paths. */
    public void updateDetails(String registration, String make, String model, Integer year,
                              String colour, String vehicleType, String fuelType,
                              LocalDate licenceDiscExpiry, LocalDate roadworthyExpiry,
                              LocalDate insuranceExpiry, BigDecimal dailyRate,
                              BigDecimal tankCapacityLitres, Integer serviceIntervalKm,
                              Integer serviceIntervalDays, String notes) {
        this.registration = registration.toUpperCase().trim();
        this.make = make;
        this.model = model;
        this.year = year;
        this.colour = colour;
        this.vehicleType = vehicleType;
        this.fuelType = fuelType != null ? fuelType : this.fuelType;
        this.licenceDiscExpiry = licenceDiscExpiry;
        this.roadworthyExpiry = roadworthyExpiry;
        this.insuranceExpiry = insuranceExpiry;
        this.dailyRate = dailyRate;
        this.tankCapacityLitres = tankCapacityLitres;
        if (serviceIntervalKm != null) this.serviceIntervalKm = serviceIntervalKm;
        this.serviceIntervalDays = serviceIntervalDays;
        this.notes = notes;
        this.updatedAt = Instant.now();
    }

    /**
     * Sets the vehicle identity, mass ratings, acquisition and valuation fields in one go.
     * Full-replace semantics: a null clears the field (except payload, which is derived).
     * <p>
     * Mass rules mirror the DB CHECK constraints so callers get a clean 400 rather
     * than a constraint-violation 500: tare cannot exceed GVM, and GVM cannot exceed
     * GCM. When payload isn't supplied it is derived as GVM − tare.
     */
    public void updateIdentity(String vin, String engineNumber, String variant, String bodyType,
                               Transmission transmission, DriveType driveType, Integer axleCount,
                               Integer gvmKg, Integer tareKg, Integer payloadKg, Integer gcmKg,
                               LocalDate acquisitionDate, AcquisitionMethod acquisitionMethod,
                               BigDecimal purchasePrice, BigDecimal currentBookValue,
                               BigDecimal currentEstimatedValue, LocalDate valuedAt) {
        if (gvmKg != null && tareKg != null && tareKg > gvmKg) {
            throw new IllegalArgumentException(
                    "Tare mass (" + tareKg + " kg) cannot exceed GVM (" + gvmKg + " kg)");
        }
        if (gvmKg != null && gcmKg != null && gvmKg > gcmKg) {
            throw new IllegalArgumentException(
                    "GVM (" + gvmKg + " kg) cannot exceed gross combination mass (" + gcmKg + " kg)");
        }

        this.vin = vin;
        this.engineNumber = engineNumber;
        this.variant = variant;
        this.bodyType = bodyType;
        this.transmission = transmission;
        this.driveType = driveType;
        this.axleCount = axleCount;
        this.gvmKg = gvmKg;
        this.tareKg = tareKg;
        this.payloadKg = payloadKg != null ? payloadKg
                : (gvmKg != null && tareKg != null ? gvmKg - tareKg : null);
        this.gcmKg = gcmKg;
        this.purchaseDate = acquisitionDate;
        this.acquisitionMethod = acquisitionMethod;
        this.purchasePrice = purchasePrice;
        this.currentBookValue = currentBookValue;
        this.currentEstimatedValue = currentEstimatedValue;
        this.valuedAt = valuedAt;
        this.updatedAt = Instant.now();
    }

    /** Same floor guard as {@link #updateOdometer(int)} — hour meters only count up. */
    public void updateEngineHours(BigDecimal newHours) {
        if (newHours.compareTo(this.engineHours) < 0) {
            throw new IllegalArgumentException(
                    "New engine hours (" + newHours + ") cannot be lower than the current reading ("
                            + engineHours + "). Hour meters only count up.");
        }
        this.engineHours = newHours;
        this.updatedAt = Instant.now();
    }

    /**
     * NEW (chunk 2): keeps the vehicle's own expiry fields — the ones
     * FleetNotificationScheduler and the list-view "expiring soon" flags read — in step
     * with the document vault and insurance profile. Types that don't map to a vehicle
     * expiry field are ignored. Pass null to clear (e.g. vehicle recorded as uninsured).
     */
    public void syncComplianceExpiry(VehicleDocumentType type, LocalDate expiry) {
        switch (type) {
            case LICENCE_DISC -> this.licenceDiscExpiry = expiry;
            case ROADWORTHY   -> this.roadworthyExpiry = expiry;
            case INSURANCE    -> this.insuranceExpiry = expiry;
            default           -> { return; }
        }
        this.updatedAt = Instant.now();
    }

    // ── Lifecycle (chunk 5) ──────────────────────────────────────────────

    /**
     * Moves the vehicle through its asset lifecycle. Illegal moves throw
     * {@link InvalidLifecycleTransitionException} (HTTP 409). Moving out of the fleet
     * (sold, transferred, written off, retired, disposed) also sets the operational status
     * to RETIRED, bypassing the operational transition table on purpose — the asset is gone,
     * whatever it was doing. Callers must make sure the vehicle is not mid-trip first.
     */
    public void changeLifecycleStatus(VehicleLifecycleStatus target) {
        if (!lifecycleStatus.canTransitionTo(target)) {
            throw new InvalidLifecycleTransitionException(lifecycleStatus, target);
        }
        this.lifecycleStatus = target;
        if (target.isOutOfFleet()) {
            this.status = VehicleStatus.RETIRED;
        }
        this.updatedAt = Instant.now();
    }

    // ── State transitions ────────────────────────────────────────────────
    // Every public transition method funnels through this single guard, same
    // pattern as earthmoving's EarthAsset.changeStatus().

    private void changeStatus(VehicleStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new InvalidVehicleStatusTransitionException(status, target);
        }
        this.status = target;
        // Retiring a vehicle through the operational status keeps the lifecycle consistent.
        // Other lifecycle states (stolen, sold, written off, ...) are left alone.
        if (target == VehicleStatus.RETIRED
                && (lifecycleStatus == VehicleLifecycleStatus.ACTIVE || lifecycleStatus == VehicleLifecycleStatus.ACQUIRED)) {
            this.lifecycleStatus = VehicleLifecycleStatus.RETIRED;
        }
        this.updatedAt = Instant.now();
    }

    /** Used by the generic status endpoint. For ON_TRIP, prefer startTripStatus() via FleetService.startTrip(). */
    public void changeStatusTo(VehicleStatus target) {
        changeStatus(target);
    }

    public void startTripStatus() {
        changeStatus(VehicleStatus.ON_TRIP);
    }

    public void endTripStatus() {
        changeStatus(VehicleStatus.AVAILABLE);
    }

    public void sendToMaintenance() {
        changeStatus(VehicleStatus.MAINTENANCE);
    }

    public void breakdown() {
        changeStatus(VehicleStatus.BREAKDOWN);
    }

    public void retire() {
        changeStatus(VehicleStatus.RETIRED);
    }

    // ── Domain logic ──────────────────────────────────────────────────────

    /**
     * FIX: previously, once the km-based interval was crossed, the method
     * short-circuited with a bare {@code return true} and a comment saying
     * the day-based check "requires a separate field" — meaning
     * serviceIntervalDays was accepted from the create form, stored, and
     * then never actually consulted by anything. Due is now genuinely
     * "km OR days, whichever comes first" — the correct semantics for a
     * backstop interval (e.g. "every 10,000km OR 180 days, whichever is sooner"
     * catches a vehicle that's driven very little but has sat for 6 months).
     */
    public boolean isDueForService() {
        boolean kmDue = (currentOdometer - lastServiceKm) >= serviceIntervalKm;
        if (kmDue) return true;

        if (serviceIntervalDays != null && lastServiceDate != null) {
            long daysSinceService = java.time.temporal.ChronoUnit.DAYS.between(lastServiceDate, LocalDate.now());
            return daysSinceService >= serviceIntervalDays;
        }
        return false;
    }

    public boolean isLicenceExpiringSoon() {
        return licenceDiscExpiry != null && licenceDiscExpiry.isBefore(LocalDate.now().plusDays(30));
    }

    public boolean isRoadworthyExpiringSoon() {
        return roadworthyExpiry != null && roadworthyExpiry.isBefore(LocalDate.now().plusDays(30));
    }

    public boolean isInsuranceExpiringSoon() {
        return insuranceExpiry != null && insuranceExpiry.isBefore(LocalDate.now().plusDays(30));
    }

    /**
     * FIX: previously accepted any int with no floor check — an odometer
     * reading typo (e.g. transposing digits: 45000 -> 4500) would silently
     * corrupt the vehicle's distance/service-due tracking. Same guard as
     * earthmoving's EarthAsset.updateHours().
     */
    public void updateOdometer(int newOdometer) {
        if (newOdometer < this.currentOdometer) {
            throw new IllegalArgumentException(
                    "New odometer reading (" + newOdometer + ") cannot be lower than the current reading ("
                            + currentOdometer + "). Odometers only count up.");
        }
        this.currentOdometer = newOdometer;
        this.updatedAt = Instant.now();
    }

    /**
     * Administrator correction of a wrong reading. Unlike {@link #updateOdometer(int)} this may go down. A service recorded at a km
     * higher than the corrected reading would make the vehicle look never due, so the last-service km is brought down with it.
     */
    public void correctOdometer(int corrected) {
        this.currentOdometer = corrected;
        if (this.lastServiceKm != null && this.lastServiceKm > corrected) this.lastServiceKm = corrected;
        this.updatedAt = Instant.now();
    }

    public void recordService(int odometerAtService) {
        this.lastServiceKm = odometerAtService;
        this.lastServiceDate = LocalDate.now();
        this.updatedAt = Instant.now();
    }

    /** Pass null to unassign. */
    public void assignDriver(UUID driverId) {
        this.assignedDriverId = driverId;
        this.updatedAt = Instant.now();
    }

    public void softDelete(UUID deletedByUserId) {
        this.deletedAt = Instant.now();
        this.deletedBy = deletedByUserId;
        this.updatedAt = Instant.now();
    }

    public boolean isDeleted() { return deletedAt != null; }

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }
}