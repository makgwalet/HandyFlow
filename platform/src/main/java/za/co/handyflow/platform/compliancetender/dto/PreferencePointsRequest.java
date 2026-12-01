package za.co.handyflow.platform.compliancetender.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * @param estimatedValue    the tender's value including VAT; decides 80/20 or 90/10
 * @param ourPrice          our bid price including VAT
 * @param lowestPrice       the lowest acceptable bid; when not known, our own price is used (full price points)
 * @param bbbeeLevel        1 to 8, or 0 for non-compliant; used when preferencePoints is not given
 * @param preferencePoints  points for specific goals when the tender document scores those instead of B-BBEE
 */
public record PreferencePointsRequest(
        @NotNull @DecimalMin("0.01") BigDecimal estimatedValue,
        @NotNull @DecimalMin("0.01") BigDecimal ourPrice,
        @DecimalMin("0.01") BigDecimal lowestPrice,
        @Min(0) @Max(8) Integer bbbeeLevel,
        @DecimalMin("0") BigDecimal preferencePoints) {}
