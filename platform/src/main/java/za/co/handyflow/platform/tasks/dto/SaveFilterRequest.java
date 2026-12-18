package za.co.handyflow.platform.tasks.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SaveFilterRequest(@NotBlank @Size(max = 100) String name, @NotBlank @Size(max = 2000) String filters) {}
