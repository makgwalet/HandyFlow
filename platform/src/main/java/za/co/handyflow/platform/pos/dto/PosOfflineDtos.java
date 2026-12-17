package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Offline selling: settings and the register of tills (O2). */
public final class PosOfflineDtos {
    private PosOfflineDtos() {}

    /** `ready` is true only when offline selling is on and every limit is set. */
    public record SettingsView(boolean enabled, boolean ready, BigDecimal maxSaleValue, BigDecimal maxTotalValue, Integer maxSales,
                               Integer maxSnapshotAgeHours, BigDecimal priceTolerancePct, Integer maxClockSkewMinutes) {}

    public record SaveSettings(boolean enabled, BigDecimal maxSaleValue, BigDecimal maxTotalValue, Integer maxSales,
                               Integer maxSnapshotAgeHours, BigDecimal priceTolerancePct, Integer maxClockSkewMinutes) {}

    public record DeviceView(UUID id, String clientDeviceId, String code, String name, UUID tillId, Instant registeredAt,
                             Instant lastSyncAt, boolean revoked, Instant revokedAt, String revokedReason) {}

    public record RegisterDevice(String clientDeviceId, String code, String name, UUID tillId) {}

    public record RevokeDevice(String reason) {}

    /** O3: what an offline till may sell, as the server prices it now. `items` is empty and `unchanged` true when the asked-for version is still current. */
    public record Snapshot(String version, Instant generatedAt, boolean pricesIncludeVat, Integer maxSnapshotAgeHours,
                           int itemCount, int skipped, boolean unchanged, java.util.List<SnapshotItem> items) {}

    public record SnapshotItem(UUID catalogueItemId, String itemName, String sku, String barcode, BigDecimal sellingPrice,
                               BigDecimal vatRate, String taxClass, BigDecimal qtyOnHand) {}
}
