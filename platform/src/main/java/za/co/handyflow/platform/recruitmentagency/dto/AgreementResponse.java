package za.co.handyflow.platform.recruitmentagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AgreementResponse(
        UUID id, UUID clientId, String agreementType, String title, String status, boolean inForce,
        BigDecimal feePct, Integer guaranteeDays, Integer paymentTermsDays, boolean exclusive, String replacementTerms,
        LocalDate validFrom, LocalDate validTo, LocalDate signedOn, String signedByName, String notes,
        Instant terminatedAt, String terminationReason, Instant createdAt, String signedFileName
) {}
