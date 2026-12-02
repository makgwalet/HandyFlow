package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AgreementRequest(
        @NotBlank String agreementType,
        @NotBlank @Size(max = 200) String title,
        BigDecimal feePct,
        Integer guaranteeDays,
        Integer paymentTermsDays,
        boolean exclusive,
        String replacementTerms,
        @NotNull LocalDate validFrom,
        LocalDate validTo,
        LocalDate signedOn,
        @Size(max = 200) String signedByName,
        String notes
) {}
