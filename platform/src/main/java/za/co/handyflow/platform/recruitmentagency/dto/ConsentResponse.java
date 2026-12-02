package za.co.handyflow.platform.recruitmentagency.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ConsentResponse(
        UUID id, String purpose, String source, String statementVersion, String reference,
        LocalDate grantedOn, LocalDate expiresOn, boolean valid, String state,
        Instant withdrawnAt, String withdrawalReason, String recordedByName, Instant createdAt
) {}
