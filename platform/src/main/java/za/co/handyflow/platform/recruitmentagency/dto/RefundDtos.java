package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class RefundDtos {
    private RefundDtos() {}

    public record RecordRefundRequest(@NotNull @Positive BigDecimal amount, @NotNull LocalDate refundedOn, @NotNull String method,
                                      String reference, UUID bankAccountId) {}

    public record RefundResponse(UUID id, UUID invoiceId, BigDecimal amount, LocalDate refundedOn, String method, String reference,
                                 String recordedByName, Instant createdAt) {}
}
