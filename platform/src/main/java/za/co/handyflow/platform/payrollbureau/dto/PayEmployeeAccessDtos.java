package za.co.handyflow.platform.payrollbureau.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PayEmployeeAccessDtos {
    private PayEmployeeAccessDtos() {}

    // ---- bureau side ----

    /** status is NONE when the employee has never been invited. */
    public record AccessRow(UUID employeeId, String employeeName, String employeeNumber, String email, boolean hasIdNumber,
                            UUID accessId, String status, Instant invitedAt, Instant acceptedAt, Instant inviteExpiresAt) {}

    public record Release(String period, int taxYear, Instant releasedAt, String releasedByName) {}

    public record ReleaseRequest(@NotBlank String period, int taxYear) {}

    // ---- employee side ----

    public record RegisterRequest(@NotBlank String inviteToken, @NotBlank @Size(min = 4, max = 20) String idLast4, @NotBlank @Size(max = 100) String password) {}

    public record LinkRequest(@NotBlank String inviteToken, @NotBlank @Size(min = 4, max = 20) String idLast4) {}

    public record RegisterResponse(String token, UUID portalUserId, String email, String fullName, UUID accessId) {}

    public record MyAccess(UUID accessId, String employeeName, String employerName) {}

    public record MyPayslip(UUID payslipId, UUID runId, String runNumber, LocalDate periodStart, LocalDate periodEnd, LocalDate payDate,
                            BigDecimal earnings, BigDecimal deductions, BigDecimal net) {}

    public record MyCertificate(String period, int taxYear, String type, Instant releasedAt) {}

    public record MyBank(String bankName, String accountMasked, String branchCode, boolean changePending, Instant changeRequestedAt) {}

    public record BankChangeRequest(@NotBlank @Size(max = 60) String bankName, @NotBlank @Size(max = 20) String accountNumber, @NotBlank @Size(max = 10) String branchCode) {}

    public record LeaveAsk(UUID leaveTypeId, LocalDate startDate, LocalDate endDate, @Size(max = 500) String note) {}

    public record EmployeeSummary(MyAccess access, List<MyPayslip> latestPayslips) {}
}
