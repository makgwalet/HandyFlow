package za.co.handyflow.platform.desk.dto;

import java.time.Instant;
import java.util.UUID;

/** A published public article as a customer reads it: no author, counts or internal status. */
public record PortalKbArticle(UUID id, String title, String summary, String body, Instant updatedAt) {}
