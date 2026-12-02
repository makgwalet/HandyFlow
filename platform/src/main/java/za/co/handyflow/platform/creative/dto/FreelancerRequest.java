package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** A freelancer on a job. {@code rateType} is HOURLY or DAILY. {@code currency} is a three-letter code (ZAR when empty); a foreign currency needs {@code exchangeRate} to rand. */
public record FreelancerRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 100) String skill,
        @NotBlank String rateType,
        @NotNull BigDecimal rate,
        @Size(max = 3) String currency,
        BigDecimal exchangeRate,
        @Size(max = 1000) String notes
) {}
