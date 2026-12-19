package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Settings an admin can change. The VAT rate is for the brokerage's tax adviser to confirm; 0 means no VAT is added.
 * clientInvoiceOnActivation is optional: leave it out to keep the current choice.
 */
public record InsBrokSettingsRequest(@NotNull BigDecimal vatRatePct, Boolean clientInvoiceOnActivation) {}
