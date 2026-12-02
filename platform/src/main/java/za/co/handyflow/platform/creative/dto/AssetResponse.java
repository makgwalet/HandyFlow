package za.co.handyflow.platform.creative.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code versions} is empty in the list view and filled, newest first, when one asset is opened. */
public record AssetResponse(UUID id, String name, String description, String kind, List<String> tags, UUID jobId, UUID customerId,
                            int currentVersion, String fileName, long fileSize, Instant createdAt, Instant updatedAt, List<Version> versions) {
    public record Version(int versionNumber, String fileName, String contentType, long fileSize, String checksum, String note, UUID uploadedBy, Instant createdAt) {}
}
