package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PayLeaveDtos {
    private PayLeaveDtos() {}

    public record LeaveType(UUID id, String code, String name, BigDecimal daysPerYear, boolean paid) {}

    public record Balance(UUID employeeId, String employeeName, UUID leaveTypeId, String leaveTypeName,
                          BigDecimal accrued, BigDecimal adjustments, BigDecimal taken, BigDecimal pending, BigDecimal balance) {}

    public record LeaveRequest(UUID id, UUID clientId, String clientName, UUID employeeId, String employeeName, UUID leaveTypeId, String leaveTypeName,
                               LocalDate startDate, LocalDate endDate, BigDecimal days, String status, String source, String note, boolean overBalance,
                               String requestedByName, Instant requestedAt, String decidedByName, Instant decidedAt, String decisionNote) {}

    public record EmployeeOption(UUID id, String name) {}

    /** What a client sees: their own types, balances and requests. */
    public record ClientLeave(List<EmployeeOption> employees, List<LeaveType> types, List<Balance> balances, List<LeaveRequest> requests) {}

    public record TypeRequest(@NotBlank @Size(max = 20) String code, @NotBlank @Size(max = 60) String name,
                              @NotNull @DecimalMin("0") @DecimalMax("60") BigDecimal daysPerYear, boolean paid) {}

    public record CreateRequest(@NotNull UUID employeeId, @NotNull UUID leaveTypeId, @NotNull LocalDate startDate, @NotNull LocalDate endDate,
                                @Size(max = 500) String note) {}

    public record NoteRequest(@Size(max = 500) String note) {}

    public record AdjustRequest(@NotNull UUID employeeId, @NotNull UUID leaveTypeId, @NotNull BigDecimal days,
                                @NotBlank @Size(max = 500) String reason, LocalDate effectiveOn) {}
}
