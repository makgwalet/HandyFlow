package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Null fields are left as they are. {@code clearFields} may name "description", "job", "customer" or "tags" to empty them. */
public record UpdateAssetRequest(
        @Size(max = 255) String name,
        @Size(max = 2000) String description,
        List<@Size(max = 60) String> tags,
        UUID jobId,
        UUID customerId,
        List<String> clearFields
) {}
