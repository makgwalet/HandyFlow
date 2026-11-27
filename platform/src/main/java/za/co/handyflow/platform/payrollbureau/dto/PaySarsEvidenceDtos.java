package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PaySarsEvidenceDtos {
    private PaySarsEvidenceDtos() {}

    public record FileInfo(UUID id, String kind, String fileName, long sizeBytes, Instant uploadedAt) {}

    /** One filing deadline and the proof held for it. state: PENDING | OVERDUE | FILED. */
    public record Row(UUID deadlineId, UUID clientId, String clientName, String consultantName, String type, String label,
                      LocalDate dueDate, String state, LocalDate filedOn, String filingReference, boolean late,
                      BigDecimal dueAmount, BigDecimal paymentAmount, LocalDate paidOn, String paymentReference,
                      String outcome, String outcomeNote, boolean missingAcknowledgement, List<FileInfo> files) {}

    public record Overview(LocalDate today, int overdue, int missingAcknowledgement, int queried, List<Row> rows) {}

    public record FilingRequest(@NotBlank @Size(max = 60) String reference, @NotNull LocalDate filedOn) {}

    public record PaymentRequest(@NotNull BigDecimal amount, @NotNull LocalDate paidOn, @NotBlank @Size(max = 60) String reference) {}

    public record OutcomeRequest(@NotBlank String outcome, @Size(max = 500) String note) {}

    public record Download(String fileName, String contentType, byte[] content) {}
}
