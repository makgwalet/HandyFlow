package za.co.handyflow.platform.creative.dto;

import java.time.Instant;
import java.util.UUID;

/** A job's client link as staff see it. {@code url} is the secret link to give the client. */
public record PortalResponse(UUID id, String state, String url, Instant expiresAt, Instant revokedAt, boolean allowActions, boolean showComments,
                             int viewCount, Instant lastViewedAt, Instant createdAt) {}
