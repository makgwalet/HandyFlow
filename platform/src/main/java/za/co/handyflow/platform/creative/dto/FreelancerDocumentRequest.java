package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record FreelancerDocumentRequest(@NotBlank @Size(max = 255) String fileName, @NotBlank String fileBase64) {}
