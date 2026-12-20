package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateLeaseRequest(
        UUID        customerId,
        @NotBlank @Size(max = 255) String lesseeName,
        @Size(max = 13) String lesseeIdNumber,
        @Email @Size(max = 255) String lesseeEmail,
        @Size(max = 20) String lesseePhone,
        @NotNull  LocalDate   startDate,
        LocalDate   endDate,                    // null = month-to-month
        @NotNull @Positive BigDecimal monthlyRent,
        @NotNull @DecimalMin("0.00") BigDecimal depositAmount,
        @Min(1) @Max(31)
        int         paymentDay,
        @DecimalMin("0.00") @DecimalMax("100.00") BigDecimal escalationRate,   // annual % e.g. 8.5
        @Size(max = 4000) String notes,
        @jakarta.validation.constraints.Pattern(regexp = "(?i)EXEMPT|STANDARD", message = "VAT treatment is EXEMPT or STANDARD") String vatTreatment   // optional: default from the property type
) {}
