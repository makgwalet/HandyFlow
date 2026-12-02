package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;

public record PriorityMatrixCell(@NotBlank String impact, @NotBlank String urgency, @NotBlank String priority) {}
