package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record CreateUnitRequest(
        @NotBlank @Size(max = 50) String unitNumber,
        @NotBlank @Pattern(regexp = "(?i)STUDIO|1BED|2BED|3BED|4BED|PENTHOUSE|COMMERCIAL|RETAIL|WAREHOUSE|PARKING|OTHER",
                message = "Unit type is not one of the allowed types") String unitType,
        Integer floorNumber,
        @Positive BigDecimal sizeSqm,
        @NotNull @DecimalMin("0.00") BigDecimal baseRent,
        @DecimalMin("0.00") BigDecimal depositAmount,
        boolean furnished, List<String> amenities
) {}
