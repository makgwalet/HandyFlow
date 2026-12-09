package za.co.handyflow.platform.collectionsagency.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record ContactLogResponse(
        UUID id, UUID debtorAccountId, LocalDate contactDate, LocalTime contactTime, String contactMethod, String outcome,
        boolean disclosedThirdPartyCollector, boolean disclosedOriginalCreditor, boolean disclosedDebtorRights,
        String notes, LocalDate promisedPaymentDate, BigDecimal promisedPaymentAmount, UUID recordedByUserId,
        String recordedByUserName,
        /** True when a time was logged and the contact-hours rule is on and the contact falls outside it; null when it cannot be judged. */
        Boolean outOfHours, String outOfHoursReason
) {}
