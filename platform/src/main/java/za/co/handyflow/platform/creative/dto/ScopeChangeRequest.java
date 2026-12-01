package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ScopeChangeRequest(
        @NotBlank @Size(max = 255) String title,
        @Size(max = 2000) String description,
        @NotNull @DecimalMin("0") @DecimalMax("100000000") BigDecimal extraAmount,
        @DecimalMin("0") @DecimalMax("100000") BigDecimal extraHours
) {}
