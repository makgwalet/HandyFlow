package za.co.handyflow.platform.accounting.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record VatPeriodResponse(
        UUID id,
        LocalDate periodStart,
        LocalDate periodEnd,
        String status,          // OPEN | CLOSED | SUBMITTED
        BigDecimal outputVat,
        BigDecimal inputVat,
        BigDecimal vatPayable,  // computed: output - input
        Instant vat201AttachedAt, // null until a VAT201 is attached (and again after its entries change)
        Instant closedAt          // null while open; a closed period takes no journals dated inside it
) {}