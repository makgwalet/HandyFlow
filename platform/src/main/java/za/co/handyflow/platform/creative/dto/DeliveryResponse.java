package za.co.handyflow.platform.creative.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code link} is the address the client opens. */
public record DeliveryResponse(UUID id, String title, String message, String state, Instant expiresAt, Instant revokedAt, Instant sentAt,
                               String recipientName, String recipientEmail, int downloadCount, Instant lastDownloadedAt, String link,
                               Instant createdAt, List<Item> items) {
    public record Item(UUID id, String fileName, long fileSize, String checksum, UUID deliverableId, UUID assetId, Integer assetVersion) {}
}
