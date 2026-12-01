package za.co.handyflow.platform.creative.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Revision rounds taken against the allowance in the quote. {@code included} and {@code remaining} are null when no allowance was set. */
public record RevisionsResponse(Integer included, int used, Integer remaining, boolean overAllowance, List<Round> rounds) {
    public record Round(UUID id, int roundNumber, String reason, UUID requestedBy, Instant createdAt, boolean overAllowance) {}
}
