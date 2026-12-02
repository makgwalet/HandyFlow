package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** A new asset with its first file. */
public record CreateAssetRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 2000) String description,
        List<@Size(max = 60) String> tags,
        UUID jobId,
        UUID customerId,
        @NotBlank @Size(max = 255) String fileName,
        @NotBlank String fileBase64,
        @Size(max = 1000) String note
) {}
