package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** Settings an admin can change. The VAT rate is for the brokerage's tax adviser to confirm; 0 means no VAT is added. */
public record InsBrokSettingsRequest(@NotNull BigDecimal vatRatePct) {}
