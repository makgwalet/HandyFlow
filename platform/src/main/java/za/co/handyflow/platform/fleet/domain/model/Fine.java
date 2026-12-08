package za.co.handyflow.platform.fleet.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A traffic fine or AARTO infringement notice against one of the company's vehicles. */
@Entity
@Table(name = "fleet_fines")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class Fine {
    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    @Column(nullable = false, length = 30)
    private String registration;

    @Column(name = "driver_id")
    private UUID driverId;

    @Column(name = "driver_name", length = 200)
    private String driverName;

    /** TRIP (found from the trip log), MANUAL (picked by a person), NOMINATED, or NONE. */
    @Column(name = "driver_source", nullable = false, length = 20)
    private String driverSource = "NONE";

    @Column(name = "notice_number", nullable = false, length = 60)
    private String noticeNumber;

    @Column(length = 150)
    private String authority;

    @Column(nullable = false)
    private boolean aarto = true;

    @Column(nullable = false, length = 500)
    private String offence;

    @Column(name = "offence_at", nullable = false)
    private Instant offenceAt;

    @Column(length = 255)
    private String location;

    @Column(name = "penalty_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal penaltyAmount;

    @Column(name = "discounted_amount", precision = 12, scale = 2)
    private BigDecimal discountedAmount;

    @Column(name = "additional_fees", nullable = false, precision = 12, scale = 2)
    private BigDecimal additionalFees = BigDecimal.ZERO;

    @Column(name = "served_on", nullable = false)
    private LocalDate servedOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private FineStage stage = FineStage.INFRINGEMENT_NOTICE;

    @Column(name = "stage_changed_on")
    private LocalDate stageChangedOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FineStatus status = FineStatus.OPEN;

    @Column(name = "nominated_driver_id")
    private UUID nominatedDriverId;

    @Column(name = "nominated_name", length = 200)
    private String nominatedName;

    @Column(name = "nominated_on")
    private LocalDate nominatedOn;

    @Column(name = "nomination_reference", length = 100)
    private String nominationReference;

    @Column(name = "paid_on")
    private LocalDate paidOn;

    @Column(name = "paid_amount", precision = 12, scale = 2)
    private BigDecimal paidAmount;

    @Column(name = "cancelled_reason", length = 500)
    private String cancelledReason;

    @Column(name = "recover_from_driver", nullable = false)
    private boolean recoverFromDriver;

    @Column(name = "recovered_amount", precision = 12, scale = 2)
    private BigDecimal recoveredAmount;

    @Column(name = "recovered_on")
    private LocalDate recoveredOn;

    @Column(length = 1000)
    private String notes;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public static Fine capture(TenantId tenantId, UUID vehicleId, String registration, UUID driverId, String driverName, String driverSource,
                               String noticeNumber, String authority, boolean aarto, String offence, Instant offenceAt, String location,
                               BigDecimal penalty, BigDecimal discounted, LocalDate servedOn, String notes, UUID by) {
        Fine f = new Fine();
        f.tenantId = tenantId;
        f.vehicleId = vehicleId;
        f.registration = registration;
        f.driverId = driverId;
        f.driverName = driverName;
        f.driverSource = driverSource;
        f.noticeNumber = noticeNumber.trim();
        f.authority = authority;
        f.aarto = aarto;
        f.offence = offence.trim();
        f.offenceAt = offenceAt;
        f.location = location;
        f.penaltyAmount = penalty;
        f.discountedAmount = discounted;
        f.servedOn = servedOn;
        f.notes = notes;
        f.createdBy = by;
        f.createdAt = f.updatedAt = Instant.now();
        return f;
    }

    private void move(FineStatus target) {
        if (!status.canMoveTo(target)) {
            throw new IllegalStateException("A fine that is " + status.name().toLowerCase().replace('_', ' ') + " cannot become " + target.name().toLowerCase().replace('_', ' '));
        }
        status = target;
        updatedAt = Instant.now();
    }

    /** The driver the company says was driving. Allowed only while the fine is still open or under representation. */
    public void assignDriver(UUID id, String name) {
        if (!status.isLive()) throw new IllegalStateException("The driver can no longer be changed on this fine");
        this.driverId = id;
        this.driverName = name;
        this.driverSource = "MANUAL";
        this.updatedAt = Instant.now();
    }

    /** AARTO: the company names the person who was driving, so the fine moves to them. */
    public void nominate(UUID driverId, String name, LocalDate on, String reference) {
        move(FineStatus.NOMINATED);
        this.nominatedDriverId = driverId;
        this.nominatedName = name;
        this.nominatedOn = on;
        this.nominationReference = reference;
        if (driverId != null) { this.driverId = driverId; this.driverName = name; this.driverSource = "NOMINATED"; }
    }

    public void lodgeRepresentation() { move(FineStatus.REPRESENTATION); }

    /** The representation or nomination was refused and the fine is back with the company. */
    public void reopen() { move(FineStatus.OPEN); }

    public void moveToStage(FineStage target, LocalDate on, BigDecimal fees) {
        if (!status.isLive()) throw new IllegalStateException("This fine is " + status.name().toLowerCase() + " and its stage cannot change");
        if (!stage.canMoveTo(target)) throw new IllegalStateException("A fine cannot go back from " + stage + " to " + target);
        this.stage = target;
        this.stageChangedOn = on;
        this.additionalFees = fees == null ? BigDecimal.ZERO : fees;
        this.updatedAt = Instant.now();
    }

    public void pay(LocalDate on, BigDecimal amount) {
        move(FineStatus.PAID);
        this.paidOn = on;
        this.paidAmount = amount;
    }

    public void cancel(String reason) {
        move(FineStatus.CANCELLED);
        this.cancelledReason = reason;
    }

    /** Whether the company will take the amount from the driver. Recorded here; the payroll deduction itself is made in HR. */
    public void setRecovery(boolean recover) {
        this.recoverFromDriver = recover;
        if (!recover) { this.recoveredAmount = null; this.recoveredOn = null; }
        this.updatedAt = Instant.now();
    }

    public void recordRecovered(BigDecimal amount, LocalDate on) {
        if (!recoverFromDriver) throw new IllegalStateException("Mark this fine as recoverable from the driver first");
        if (status != FineStatus.PAID) throw new IllegalStateException("Record the recovery after the fine has been paid");
        if (paidAmount != null && amount.compareTo(paidAmount) > 0) throw new IllegalArgumentException("The amount recovered cannot be more than the amount paid");
        this.recoveredAmount = amount;
        this.recoveredOn = on;
        this.updatedAt = Instant.now();
    }
}
