package za.co.handyflow.platform.creative.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the client sees. No internal ids beyond the item ids needed to download. */
public record PublicDeliveryResponse(String companyName, String title, String message, Instant expiresAt, List<Item> items) {
    public record Item(UUID id, String fileName, long fileSize) {}
}
