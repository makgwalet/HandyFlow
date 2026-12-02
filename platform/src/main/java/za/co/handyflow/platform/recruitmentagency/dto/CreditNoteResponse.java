package za.co.handyflow.platform.recruitmentagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CreditNoteResponse(
        UUID id, UUID invoiceId, String creditNoteNumber, String reason,
        BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total, String issuedByName, Instant issuedAt
) {}
