package za.co.handyflow.platform.accountant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** {@code reason} is needed to send a reviewed or signed-off file back, and when one person prepares and reviews or signs off. */
public record UpdateWorkpaperStatusRequest(
        @NotBlank String status,
        UUID reviewedBy,
        @Size(max = 300) String reason
) {
}
