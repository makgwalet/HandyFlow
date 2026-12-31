package za.co.handyflow.platform.recruitmentagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Temp staffing: assignments, weekly timesheets, and what is approved and ready to bill. */
public final class TempDtos {
    private TempDtos() {}

    /** Overtime fields are optional; the defaults are 45 hours and time-and-a-half on both sides. */
    public record AssignmentRequest(UUID clientId, UUID candidateId, String roleTitle, LocalDate startDate, LocalDate endDate,
                                    BigDecimal payRate, BigDecimal billRate, BigDecimal overtimeAfterHours,
                                    BigDecimal overtimePayMultiplier, BigDecimal overtimeBillMultiplier,
                                    BigDecimal sundayPayMultiplier, BigDecimal sundayBillMultiplier,
                                    BigDecimal holidayPayMultiplier, BigDecimal holidayBillMultiplier, String notes) {
        /** Without Sunday or holiday premiums. */
        public AssignmentRequest(UUID clientId, UUID candidateId, String roleTitle, LocalDate startDate, LocalDate endDate,
                                 BigDecimal payRate, BigDecimal billRate, BigDecimal overtimeAfterHours,
                                 BigDecimal overtimePayMultiplier, BigDecimal overtimeBillMultiplier, String notes) {
            this(clientId, candidateId, roleTitle, startDate, endDate, payRate, billRate, overtimeAfterHours, overtimePayMultiplier,
                    overtimeBillMultiplier, null, null, null, null, notes);
        }
    }

    public record EndAssignmentRequest(LocalDate endDate) {}

    public record AssignmentResponse(UUID id, UUID clientId, String clientName, UUID candidateId, String candidateName, String roleTitle,
                                     LocalDate startDate, LocalDate endDate, BigDecimal payRate, BigDecimal billRate,
                                     BigDecimal overtimeAfterHours, BigDecimal overtimePayMultiplier, BigDecimal overtimeBillMultiplier,
                                     BigDecimal sundayPayMultiplier, BigDecimal sundayBillMultiplier,
                                     BigDecimal holidayPayMultiplier, BigDecimal holidayBillMultiplier, String status, String notes, Instant createdAt) {}

    /** {@code hours} is Monday first, seven values. */
    public record TimesheetRequest(List<BigDecimal> hours, String notes, List<Boolean> extraHolidays) {
        public TimesheetRequest(List<BigDecimal> hours, String notes) {
            this(hours, notes, null);
        }
    }

    public record RejectRequest(String reason) {}

    /** Amounts are frozen at approval; before that they are what the week would be worth at today's rates. */
    public record TimesheetResponse(UUID id, UUID assignmentId, LocalDate weekStart, List<BigDecimal> hours, BigDecimal totalHours,
                                    BigDecimal regularHours, BigDecimal overtimeHours, BigDecimal payAmount, BigDecimal billAmount,
                                    BigDecimal sundayHours, BigDecimal holidayHours, List<String> dayKinds, List<Boolean> extraHolidays,
                                    boolean amountsFinal, String status, String notes, Instant submittedAt, String decidedByName,
                                    Instant decidedAt, String rejectReason, UUID invoiceId,
                                    String clientResponse, String clientResponseName, Instant clientResponseAt, String clientComment) {}

    public record PendingTimesheet(TimesheetResponse timesheet, String candidateName, String clientName, String roleTitle) {}

    /** Which client to invoice and how. {@code throughWeekStart} (optional) leaves out weeks that start after it. */
    public record InvoiceTempRequest(LocalDate invoiceDate, LocalDate dueDate, boolean includeVat, LocalDate throughWeekStart, java.util.List<za.co.handyflow.platform.shared.InvoiceVat.Lower> lowerVat) {}

    /** Approved hours per client that are not invoiced yet. */
    public record ClientBillable(UUID clientId, String clientName, int weeks, BigDecimal hours, BigDecimal billAmount, BigDecimal payAmount,
                                 BigDecimal margin) {}
}
