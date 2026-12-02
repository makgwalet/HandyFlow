package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;

public record KbStatusRequest(@NotBlank String status) {}
