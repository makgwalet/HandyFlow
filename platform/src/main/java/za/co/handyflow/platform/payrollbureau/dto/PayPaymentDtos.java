package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PayPaymentDtos {
    private PayPaymentDtos() {}

    /** One finalised run and where its payment stands. state: NO_FILE | MADE | SENT | PAID. */
    public record Row(UUID runId, String runNumber, UUID clientId, String clientName, String consultantName, LocalDate payDate,
                      BigDecimal totalNet, UUID fileId, Integer fileNumber, Integer paymentCount, BigDecimal fileTotal,
                      String state, String madeByName, Instant sentAt, LocalDate paidOn, String bankReference,
                      int openReturns, BigDecimal openReturnedAmount, boolean overdue) {}

    public record Overview(LocalDate today, int noFile, int made, int sent, int overdue, int openReturns, List<Row> rows) {}

    public record Return(UUID id, UUID employeeId, String employeeName, BigDecimal amount, String reason, String status,
                         Instant returnedAt, LocalDate repaidOn, String repaidReference) {}

    public record PayableEmployee(UUID employeeId, String employeeName, BigDecimal amount) {}

    public record RunPayments(UUID runId, String state, List<Return> returns, List<PayableEmployee> employees) {}

    public record PaidRequest(@NotNull LocalDate paidOn, @NotBlank @Size(max = 60) String reference) {}

    public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {}

    public record ReturnRequest(@NotNull UUID employeeId, @NotBlank @Size(max = 500) String reason) {}

    public record RepaidRequest(@NotNull LocalDate repaidOn, @NotBlank @Size(max = 60) String reference) {}
}
