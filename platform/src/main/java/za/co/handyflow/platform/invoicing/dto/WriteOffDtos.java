package za.co.handyflow.platform.invoicing.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class WriteOffDtos {
    private WriteOffDtos() {}

    public record RequestBody(BigDecimal amount, String reason, Boolean debtSold) {}
    public record DecisionBody(String note) {}
    public record RecoveryBody(BigDecimal amount, UUID bankAccountId, LocalDate receivedOn, String reference) {}
    public record SettingsBody(Boolean vatPaymentsBasis, Integer reliefYears) {}
    public record Settings(boolean vatPaymentsBasis, int reliefYears) {}

    public record Response(UUID id, UUID invoiceId, String invoiceNumber, int seq, BigDecimal amount, BigDecimal vatAmount, boolean reliefClaimed,
                           String reliefNote, boolean debtSold, String reason, String status, UUID requestedBy, Instant requestedAt, UUID decidedBy,
                           Instant decidedAt, String decisionNote, LocalDate writtenOffOn, BigDecimal recovered, BigDecimal recoveredVat) {}
}
