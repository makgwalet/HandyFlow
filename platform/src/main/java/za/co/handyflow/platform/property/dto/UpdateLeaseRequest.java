package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateLeaseRequest(
        @Positive BigDecimal monthlyRent,
        LocalDate  endDate,
        @Min(1) @Max(31) Integer paymentDay,
        @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal escalationRate,
        @Size(max = 4000) String notes,
        @jakarta.validation.constraints.Pattern(regexp = "(?i)EXEMPT|STANDARD", message = "VAT treatment is EXEMPT or STANDARD") String vatTreatment
) {}
