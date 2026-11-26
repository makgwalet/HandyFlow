package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PayExceptionDtos {
    private PayExceptionDtos() {}

    public record Item(UUID id, UUID runId, String runNumber, String runStatus, LocalDate payDate,
                       UUID clientId, String clientName, UUID consultantUserId, String consultantName,
                       String severity, String code, UUID employeeId, String employeeName, String message,
                       String status, String note, String explainedByName, Instant explainedAt, Instant firstSeenAt) {}

    public record Workspace(int blocking, int open, int explained, List<Item> items) {}

    public record ExplainRequest(@NotBlank @Size(max = 1000) String note) {}
}
