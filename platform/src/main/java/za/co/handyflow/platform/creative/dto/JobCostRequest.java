package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record JobCostRequest(
        @NotBlank @Size(max = 255) String description,
        @Size(max = 255) String supplier,
        @NotNull @DecimalMin("0") @DecimalMax("100000000") BigDecimal amount,
        @NotNull LocalDate costDate
) {}
