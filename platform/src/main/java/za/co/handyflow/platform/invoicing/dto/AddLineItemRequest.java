package za.co.handyflow.platform.invoicing.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public record AddLineItemRequest(
        // nullable — allows free-typed items
        UUID catalogueItemId,

        @NotBlank(message = "Description is required")
        String description,

        @NotBlank(message = "Unit is required")
        String unit,

        @NotNull @DecimalMin("0.01")
        BigDecimal quantity,

        @NotNull @DecimalMin("0.00")
        BigDecimal unitPrice,

        @DecimalMin("0.00") @DecimalMax("100.00")
        BigDecimal vatRate,

        /** A percentage off quantity x unit price (0 to 100); empty means none. */
        @DecimalMin(value = "0.00", message = "A discount must be between 0% and 100%")
        @DecimalMax(value = "100.00", message = "A discount must be between 0% and 100%")
        BigDecimal discountPercent
) {
    /** Without a discount. */
    public AddLineItemRequest(UUID catalogueItemId, String description, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal vatRate) {
        this(catalogueItemId, description, unit, quantity, unitPrice, vatRate, null);
    }
}