package za.co.handyflow.platform.fleet.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One issued logbook. {@code checkCode} is the start of the stored file's SHA-256, for matching a printed copy to the file on record. */
public record LogbookIssueResponse(
        UUID id,
        UUID vehicleId,
        UUID driverId,
        LocalDate periodFrom,
        LocalDate periodTo,
        String documentNumber,
        String fileName,
        long sizeBytes,
        String checkCode,
        Integer openingOdometer,
        Integer closingOdometer,
        int totalKm,
        int businessKm,
        int privateKm,
        int tripCount,
        Instant issuedAt
) {}
