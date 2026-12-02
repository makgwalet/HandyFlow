package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Creates or changes a retainer. {@code customerId} is needed to create and ignored when changing. On a change, empty
 * {@code includedHours}, {@code overageRate} and {@code endDate} are left as they are unless named in {@code clearFields}.
 */
public record RetainerRequest(
        UUID customerId,
        @NotBlank @Size(max = 255) String title,
        @NotNull @DecimalMin("0") @DecimalMax("100000000") BigDecimal monthlyFee,
        @DecimalMin("0") @DecimalMax("10000") BigDecimal includedHours,
        @DecimalMin("0") @DecimalMax("100000") BigDecimal overageRate,
        LocalDate startDate,
        LocalDate endDate,
        @Size(max = 2000) String notes,
        List<String> clearFields
) {}
