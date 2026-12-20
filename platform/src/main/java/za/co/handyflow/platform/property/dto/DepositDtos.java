package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Deposit register and statutory notices (PR-3). */
public final class DepositDtos {
    private DepositDtos() {}

    public record RateRequest(@NotNull LocalDate effectiveFrom,
                              @NotNull @DecimalMin("0.000") @DecimalMax("50.000") BigDecimal annualPercent,
                              @Size(max = 200) String note) {}
    public record RateResponse(LocalDate effectiveFrom, BigDecimal annualPercent, String note) {}

    public record DeductionRequest(@NotBlank @Size(max = 200) String item, @NotBlank @Size(max = 500) String reason,
                                   @NotBlank @Size(max = 500) String evidence, @NotNull @Positive BigDecimal amount) {}
    public record DeductionResponse(UUID id, String item, String reason, String evidence, BigDecimal amount) {}

    public record SettleRequest(@NotNull Boolean outgoingInspectionAttended, LocalDate restoredOn, UUID bankAccountId) {}

    public record InterestMonth(String month, BigDecimal ratePercent, BigDecimal interest, BigDecimal closing) {}

    public record SettlementInfo(LocalDate settledOn, BigDecimal held, BigDecimal interest, BigDecimal deductions, BigDecimal applied,
                                 BigDecimal shortfall, BigDecimal refunded, LocalDate refundDue) {}

    /** status: NOT_PAID, PART_PAID, HELD, SETTLED. refundDeadline is set once the lease has ended. */
    public record DepositStatement(UUID leaseId, String lessee, String unit, BigDecimal required, BigDecimal held, BigDecimal interest,
                                   BigDecimal deductions, BigDecimal refundIfSettledToday, String status, LocalDate leaseEnd,
                                   LocalDate refundDeadline, boolean refundOverdue, List<DeductionResponse> deductionItems,
                                   List<InterestMonth> interestMonths, SettlementInfo settlement, List<String> warnings) {}

    public record RegisterRow(UUID leaseId, String lessee, String unit, BigDecimal required, BigDecimal held, BigDecimal interest,
                              String status, LocalDate leaseEnd, LocalDate refundDeadline, boolean refundOverdue) {}

    public record GiveNoticeRequest(LocalDate givenOn, @Size(max = 20) String channel, @Size(max = 1000) String details) {}

    public record NoticeResponse(UUID id, String type, String number, LocalDate givenOn, String channel, LocalDate termEnd,
                                 LocalDate windowFrom, LocalDate windowTo, String timing, LocalDate effectiveDate, BigDecimal proposedRent,
                                 String details, String status, String warning) {}

    /** The state of the expiry notice for the lease's current term. */
    public record CpaStatus(UUID leaseId, boolean applies, LocalDate endDate, LocalDate windowFrom, LocalDate windowTo, String timingToday,
                            int businessDaysLeft, NoticeResponse expiryNotice, BigDecimal proposedRent, String message) {}
}
