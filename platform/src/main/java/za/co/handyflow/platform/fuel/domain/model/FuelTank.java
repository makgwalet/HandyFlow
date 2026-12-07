// fuel/domain/model/FuelTank.java

package za.co.handyflow.platform.fuel.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "fuel_tanks")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class FuelTank {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value",
            column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(nullable = false)
    private String name;

    @Column(name = "fuel_type", nullable = false)
    private String fuelType;

    @Column(name = "capacity_litres", nullable = false, precision = 12, scale = 2)
    private BigDecimal capacityLitres;

    @Column(name = "current_litres", nullable = false, precision = 12, scale = 2)
    private BigDecimal currentLitres = BigDecimal.ZERO;

    // Fuel cost/margin engine — weighted-average cost, recalculated on
    // every receipt in addStock(). Nullable: a brand-new tank with no
    // receipts yet has no WAC. See V271's own migration comment for the
    // fuller design context.
    @Column(name = "cost_per_litre_wac", precision = 10, scale = 4)
    private BigDecimal costPerLitreWac;

    private String location;

    @Column(name = "depot_id")
    private UUID depotId;

    @Column(name = "safety_stock_litres", nullable = false, precision = 12, scale = 2)
    private BigDecimal safetyStockLitres = BigDecimal.ZERO;
    private String notes;

    private BigDecimal lowThresholdPct;

    @Column(nullable = false)
    private boolean active = true;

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

    public static FuelTank create(TenantId tenantId, String name, String fuelType,
                                  BigDecimal capacityLitres, String location,
                                  BigDecimal lowThresholdPct) {
        FuelTank t = new FuelTank();
        t.tenantId        = tenantId;
        t.name            = name.trim();
        t.fuelType        = fuelType.toUpperCase();
        t.capacityLitres  = capacityLitres;
        t.currentLitres   = BigDecimal.ZERO;
        t.location        = location;
        t.lowThresholdPct = lowThresholdPct;
        t.active          = true;
        t.createdAt       = Instant.now();
        t.updatedAt       = Instant.now();
        return t;
    }

    // FIX: closes the confirmed "no tank edit" gap — a tank's name,
    // fuel type, capacity, location, and low-stock threshold could
    // previously only ever be set once, at creation.
    public void update(String name, String fuelType, BigDecimal capacityLitres,
                       String location, BigDecimal lowThresholdPct) {
        // Audit E8. Changing the fuel type of a tank that holds fuel would silently relabel it (a full diesel tank becoming petrol), and a
        // capacity below the level gives a fill above 100%. Empty the tank first (an adjustment to zero), then change the type.
        String newType = fuelType.toUpperCase();
        if (this.currentLitres != null && this.currentLitres.signum() > 0 && this.fuelType != null && !this.fuelType.equalsIgnoreCase(newType)) {
            throw new IllegalStateException("Cannot change the fuel type of " + this.name + ": it holds " + this.currentLitres.stripTrailingZeros().toPlainString()
                    + " L of " + this.fuelType + ". Empty it with a stock adjustment first.");
        }
        if (this.currentLitres != null && capacityLitres.compareTo(this.currentLitres) < 0) {
            throw new IllegalArgumentException("Capacity cannot be below the current level of " + this.currentLitres.stripTrailingZeros().toPlainString() + " L.");
        }
        this.name            = name.trim();
        this.fuelType        = newType;
        this.capacityLitres  = capacityLitres;
        this.location        = location;
        this.lowThresholdPct = lowThresholdPct;
        this.updatedAt       = Instant.now();
    }

    // FIX (fuel cost/margin engine, agreed design): now takes the
    // receipt's price so it can recalculate the tank's running
    // weighted-average cost on every fill-up. Standard WAC formula:
    // (currentLitres * currentWac + receivedLitres * receiptPrice) /
    // (currentLitres + receivedLitres). First-ever receipt on a tank
    // with no prior WAC just becomes the WAC outright (currentLitres is
    // 0, so the formula reduces to receiptPrice directly — no special
    // case needed).
    public BigDecimal addStock(BigDecimal litres, BigDecimal receiptPricePerLitre) {
        if (litres == null || litres.signum() <= 0) {
            throw new IllegalArgumentException("Litres must be greater than zero.");
        }
        BigDecimal newLevel = this.currentLitres.add(litres);
        if (newLevel.compareTo(this.capacityLitres) > 0) {
            throw new IllegalArgumentException(
                    "Cannot add " + litres + "L — tank capacity (" +
                            capacityLitres + "L) would be exceeded. Current: " +
                            currentLitres + "L"
            );
        }
        BigDecimal existingValue = this.currentLitres.multiply(
                this.costPerLitreWac != null ? this.costPerLitreWac : BigDecimal.ZERO);
        BigDecimal incomingValue = litres.multiply(receiptPricePerLitre);
        this.costPerLitreWac = newLevel.compareTo(BigDecimal.ZERO) > 0
                ? existingValue.add(incomingValue).divide(newLevel, 4, java.math.RoundingMode.HALF_UP)
                : this.costPerLitreWac;
        this.currentLitres = newLevel;
        this.updatedAt     = Instant.now();
        return this.currentLitres;
    }

    /**
     * Late freight: adds {@code amount} (rand) to the value of the fuel now in the tank, which moves the weighted-average cost by
     * amount / current litres. Does nothing for an empty tank or one with no cost yet. Litres do not change.
     */
    public void absorbCost(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || this.costPerLitreWac == null || this.currentLitres.signum() <= 0) return;
        this.costPerLitreWac = this.costPerLitreWac.add(amount.divide(this.currentLitres, 4, java.math.RoundingMode.HALF_UP));
        this.updatedAt = Instant.now();
    }

    /**
     * Puts litres back after a reversed dispatch or delivery. Capacity is
     * still enforced, but the weighted-average cost is left alone: the
     * fuel returns at the cost it left at.
     */
    public BigDecimal restoreStock(BigDecimal litres) {
        BigDecimal newLevel = this.currentLitres.add(litres);
        if (newLevel.compareTo(this.capacityLitres) > 0) {
            throw new IllegalStateException("Cannot reverse: restoring " + litres
                    + "L would exceed the tank capacity (" + capacityLitres + "L, now " + currentLitres + "L).");
        }
        this.currentLitres = newLevel;
        this.updatedAt     = Instant.now();
        return newLevel;
    }

    /** Which depot the tank belongs to and how much must be kept back from promises. */
    public void place(UUID depotId, BigDecimal safetyStockLitres) {
        if (safetyStockLitres == null || safetyStockLitres.signum() < 0) {
            throw new IllegalArgumentException("Safety stock cannot be negative.");
        }
        if (safetyStockLitres.compareTo(this.capacityLitres) > 0) {
            throw new IllegalArgumentException("Safety stock cannot exceed the tank capacity (" + capacityLitres + "L).");
        }
        this.depotId = depotId;
        this.safetyStockLitres = safetyStockLitres;
        this.updatedAt = Instant.now();
    }

    /**
     * Applies a signed correction (stocktake). Unlike dispatch/receipt it never
     * touches the weighted-average cost. Refuses to go below zero or above capacity.
     */
    public BigDecimal adjust(BigDecimal deltaLitres) {
        if (deltaLitres == null || deltaLitres.signum() == 0) {
            throw new IllegalArgumentException("An adjustment cannot be zero litres.");
        }
        BigDecimal newLevel = this.currentLitres.add(deltaLitres);
        if (newLevel.signum() < 0) {
            throw new IllegalArgumentException("Adjustment would take the tank below zero (now " + currentLitres + "L).");
        }
        if (newLevel.compareTo(this.capacityLitres) > 0) {
            throw new IllegalArgumentException("Adjustment would exceed the tank capacity (" + capacityLitres + "L).");
        }
        this.currentLitres = newLevel;
        this.updatedAt = Instant.now();
        return newLevel;
    }

    /** Takes a reversed receipt's litres out and takes its price out of the weighted-average cost (audit E6). */
    public BigDecimal removeReceiptStock(BigDecimal litres, BigDecimal receiptLandedPrice) {
        BigDecimal levelBefore = this.currentLitres;
        removeStock(litres);
        this.costPerLitreWac = za.co.handyflow.platform.fuel.application.internal.FuelWacRules.unwind(levelBefore, this.costPerLitreWac, litres, receiptLandedPrice);
        return this.currentLitres;
    }

    public BigDecimal removeStock(BigDecimal litres) {
        if (litres == null || litres.signum() <= 0) {
            throw new IllegalArgumentException("Litres must be greater than zero.");
        }
        if (litres.compareTo(this.currentLitres) > 0) {
            throw new IllegalArgumentException(
                    "Insufficient fuel. Requested: " + litres +
                            "L, Available: " + currentLitres + "L"
            );
        }
        this.currentLitres = this.currentLitres.subtract(litres);
        this.updatedAt     = Instant.now();
        return this.currentLitres;
    }

    public BigDecimal getFillPercentage() {
        if (capacityLitres.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO;
        return currentLitres
                .multiply(new BigDecimal("100"))
                .divide(capacityLitres, 1, java.math.RoundingMode.HALF_UP);
    }

    public boolean isLow() {
        // FIX: uses this tank's own lowThresholdPct when set — WHY 20%
        // as the fallback? Industry standard low-fuel alert threshold,
        // kept as the default for tanks with no override.
        BigDecimal threshold = lowThresholdPct != null ? lowThresholdPct : new BigDecimal("20");
        return getFillPercentage().compareTo(threshold) <= 0;
    }

    public void softDelete(UUID deletedByUserId) {
        this.deletedAt = Instant.now();
        this.deletedBy = deletedByUserId;
        this.active    = false;
        this.updatedAt = Instant.now();
    }

    public boolean isDeleted() { return deletedAt != null; }

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }
}