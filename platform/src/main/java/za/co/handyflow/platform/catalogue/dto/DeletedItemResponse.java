package za.co.handyflow.platform.catalogue.dto;

import java.time.Instant;
import java.util.UUID;

/** A deleted item in the restore list. */
public record DeletedItemResponse(UUID id, String name, String sku, boolean variant, Instant deletedAt) {}
