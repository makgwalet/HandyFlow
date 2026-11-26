package za.co.handyflow.platform.payrollbureau.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PayInputDtos {
    private PayInputDtos() {}

    public record OpenPeriodRequest(LocalDate periodStart, LocalDate periodEnd, LocalDate payDate) {}
    public record ExtendRequest(LocalDate cutoffDate) {}
    public record NotesRequest(String notes) {}
    public record RejectRequest(String reason) {}

    public record AddLineRequest(String type, UUID employeeId, UUID componentId, BigDecimal amount,
                                 String firstName, String lastName, String idNumber, String taxNumber,
                                 LocalDate startDate, LocalDate endDate, BigDecimal grossSalary,
                                 String bankName, String bankAccountNumber, String bankBranchCode, String note) {}

    public record Period(UUID id, UUID clientId, String clientName, LocalDate periodStart, LocalDate periodEnd, LocalDate payDate,
                         LocalDate cutoffDate, String status, String notes, Instant submittedAt,
                         int lines, int pending, int accepted, int rejected, boolean editable) {}

    public record Line(UUID id, String type, String status, UUID employeeId, String employeeName, UUID componentId, String componentName,
                       BigDecimal amount, String firstName, String lastName, String idNumber, String taxNumber,
                       LocalDate startDate, LocalDate endDate, BigDecimal grossSalary,
                       String bankName, String bankAccountNumber, String bankBranchCode,
                       String note, String rejectReason, String appliedNote) {}

    public record PeriodDetail(Period period, List<Line> lines) {}

    public record Option(UUID id, String name, String code) {}
    public record Options(List<Option> employees, List<Option> components) {}

    public record QueueRow(UUID periodId, UUID clientId, String clientName, String consultantName, LocalDate periodStart, LocalDate periodEnd,
                           LocalDate payDate, LocalDate cutoffDate, Instant submittedAt, int pendingLines) {}
}
