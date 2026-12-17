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
}
