package za.co.handyflow.platform.supplychain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** SC3. Requests and views for stock counts. A blind count's expected quantity and variance are left null by the server, not hidden by the screen. */
public final class StockCountDtos {
    private StockCountDtos() {}

    /** Open a count of one location. {@code catalogueItemIds} null or empty counts every stock record at the location. */
    public record CreateCount(UUID locationId, boolean blind, String notes, List<UUID> catalogueItemIds) {}

    public record CountEntry(UUID lineId, BigDecimal countedQty, String reasonCode) {}

    public record RecordCounts(List<CountEntry> entries) {}

    public record ReviewNote(String note) {}

    public record UpdatePolicy(BigDecimal varianceThreshold, Integer repeatCounts) {}

    public record PolicyView(BigDecimal varianceThreshold, int repeatCounts) {}

    public record LineView(UUID id, UUID countId, UUID inventoryId, UUID catalogueItemId, BigDecimal expectedQty, BigDecimal countedQty, BigDecimal varianceQty,
                           BigDecimal unitCost, BigDecimal varianceAmount, String reasonCode, String status, String reviewReasons,
                           String reviewedByName, Instant reviewedAt, String reviewNote, boolean applied) {}

    public record CountView(UUID id, String countNumber, UUID locationId, String status, boolean blind, String notes, String createdByName,
                            Instant createdAt, Instant submittedAt, Instant closedAt, boolean expectedHidden, List<LineView> lines) {}

    public record CountSummary(UUID id, String countNumber, UUID locationId, String status, boolean blind, Instant createdAt, Instant submittedAt) {}
}
