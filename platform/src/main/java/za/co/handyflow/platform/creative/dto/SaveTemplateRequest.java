package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SaveTemplateRequest(@NotBlank @Size(max = 255) String name) {}
