package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreatePaymentRequest(
        @Min(2000) @Max(2100) int periodYear,
        @Min(1) @Max(12) int periodMonth,
        @NotNull @Positive BigDecimal amountDue,
        @NotNull LocalDate dueDate,
        @Size(max = 4000) String notes
) {}
