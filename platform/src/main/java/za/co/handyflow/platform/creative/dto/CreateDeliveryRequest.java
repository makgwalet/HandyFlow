package za.co.handyflow.platform.creative.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** Files to share: some of the job's deliverables and/or pinned versions of library assets. {@code sendEmail} needs a recipient email. */
public record CreateDeliveryRequest(
        @NotBlank @Size(max = 255) String title,
        @Size(max = 2000) String message,
        Integer expiresInDays,
        List<UUID> deliverableIds,
        @Valid List<AssetRef> assets,
        @Size(max = 255) String recipientName,
        @Email @Size(max = 255) String recipientEmail,
        boolean sendEmail
) {
    public record AssetRef(@NotNull UUID assetId, @NotNull Integer versionNumber) {}
}
