package za.co.handyflow.platform.catalogue.dto;

import java.time.Instant;
import java.util.UUID;

/** One line of an item's history. {@code actorName} is null when the person is unknown or no longer active. */
public record CatalogueHistoryResponse(UUID id, String action, String detail, UUID actorId, Instant at, String actorName) {
    /** Without the name, so older callers keep compiling. */
    public CatalogueHistoryResponse(UUID id, String action, String detail, UUID actorId, Instant at) {
        this(id, action, detail, actorId, at, null);
    }
}
