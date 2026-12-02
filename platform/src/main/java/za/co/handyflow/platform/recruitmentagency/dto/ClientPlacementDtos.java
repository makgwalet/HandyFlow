package za.co.handyflow.platform.recruitmentagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class ClientPlacementDtos {
    private ClientPlacementDtos() {}

    /** One person put forward to this client for one role, with the money that came of it. Newest first. */
    public record ClientPlacementRow(UUID placementId, UUID requisitionId, String roleTitle, UUID candidateId, String candidateName,
                                     String stage, BigDecimal offeredSalary, BigDecimal feeAmount, Instant placedAt,
                                     LocalDate guaranteeEndsAt, UUID invoiceId, String invoiceNumber, String invoiceStatus,
                                     BigDecimal invoiceTotal, BigDecimal outstanding) {}
}
