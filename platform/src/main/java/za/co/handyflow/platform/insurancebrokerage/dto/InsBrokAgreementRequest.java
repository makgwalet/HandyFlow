package za.co.handyflow.platform.insurancebrokerage.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** What an insurer has agreed to pay. A blank line of business means every cover. */
public record InsBrokAgreementRequest(
        @NotNull UUID insurerId,
        @Size(max = 30) String lineOfBusiness,
        @NotNull BigDecimal ratePct,
        @NotNull LocalDate effectiveFrom,
        LocalDate effectiveTo,
        @Size(max = 500) String notes) {}
