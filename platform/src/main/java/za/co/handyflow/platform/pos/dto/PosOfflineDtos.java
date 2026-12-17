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

    /** O4: what a till uploads. Only items, prices and cash. A customer, a split, a card or a reference makes the sale refused, so none are carried here. */
    public record SyncRequest(String clientDeviceId, java.util.List<SyncSale> sales) {}

    public record SyncSale(String clientTransactionId, String localNumber, Instant soldAt, UUID cashSessionId, String paymentMethod,
                           BigDecimal amountTendered, BigDecimal transactionDiscountPct, UUID customerId, boolean hasSplit,
                           java.util.List<SyncLine> items) {}

    public record SyncLine(UUID catalogueItemId, String itemName, BigDecimal qty, BigDecimal unitPrice, BigDecimal discountPct) {}

    /** One answer per uploaded sale. `result` is ACCEPTED, DUPLICATE, EXCEPTION or REJECTED. */
    public record SyncResult(String clientTransactionId, String result, String reason, UUID saleId, String transactionNumber) {}

    public record SyncResponse(java.util.List<SyncResult> results) {}

    public record ExceptionRow(UUID id, String clientTransactionId, String result, String reason, String localNumber, Instant soldAt,
                               Instant receivedAt, UUID deviceId, String payload, String stockNote, UUID saleId) {}

    public record DismissRequest(String note) {}

    /** O9: posting a held sale. The sale is made as the till made it; `stockNote` says what was short, if anything. */
    public record PostResult(UUID saleId, String transactionNumber, String stockNote) {}
}
