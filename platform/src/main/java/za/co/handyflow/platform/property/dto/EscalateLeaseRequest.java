package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record EscalateLeaseRequest(
        @DecimalMin("0.01") @DecimalMax("100.00") BigDecimal escalationPercent,
        @Positive BigDecimal newMonthlyRent
) {}
