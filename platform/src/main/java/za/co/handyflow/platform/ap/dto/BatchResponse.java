package za.co.handyflow.platform.ap.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record BatchResponse(
        UUID               id,
        String             batchNumber,
        UUID               bankAccountId,
        String             bankAccountName,
        String             description,
        BigDecimal         totalAmount,
        int                billCount,
        String             status,
        LocalDate          paymentDate,
        String             paymentRef,
        boolean            hasPop,
        List<BillResponse> bills,
        Instant            submittedAt,
        Instant            paidAt,
        Instant            createdAt,
        String             madeByName,
        String             releasedByName,
        String             confirmedByName,
        // The last bank file: who took it, when, a SHA-256 of its content, and how many times it was taken (V1557)
        String             exportedByName,
        Instant            exportedAt,
        String             exportSha256,
        int                exportCount
) {}
