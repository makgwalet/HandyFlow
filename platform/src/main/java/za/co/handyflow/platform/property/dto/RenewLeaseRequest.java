package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RenewLeaseRequest(
        @NotNull LocalDate  newEndDate,
        @Positive BigDecimal newMonthlyRent,
        @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal newEscalationRate
) {}
