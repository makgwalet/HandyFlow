package za.co.handyflow.platform.fleet.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Capture a fine. Leave {@code driverId} out to have the driver found from the trip log. */
public record CreateFineRequest(
        @NotNull UUID vehicleId,
        UUID driverId,
        @NotNull @Size(max = 60) String noticeNumber,
        @Size(max = 150) String authority,
        Boolean aarto,
        @NotNull @Size(max = 500) String offence,
        @NotNull Instant offenceAt,
        @Size(max = 255) String location,
        @NotNull BigDecimal penaltyAmount,
        BigDecimal discountedAmount,
        @NotNull LocalDate servedOn,
        @Size(max = 1000) String notes
) {}
