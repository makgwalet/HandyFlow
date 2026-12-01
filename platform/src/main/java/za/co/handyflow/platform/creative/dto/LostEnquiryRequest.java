package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LostEnquiryRequest(@NotBlank @Size(max = 1000) String reason) {}
