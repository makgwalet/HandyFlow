package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotBlank;

/** The month to invoice, as 2026-11. */
public record BillRetainerRequest(@NotBlank String period) {}
