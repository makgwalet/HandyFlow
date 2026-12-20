package za.co.handyflow.platform.insurance.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Premium calendar and sum-insured review shapes. */
public final class InsPremiumDtos {
    private InsPremiumDtos() {}

    /** {@code state}: PAID, CANCELLED, OVERDUE, DUE_SOON or UPCOMING (worked out from the date). */
    public record InstalmentResponse(UUID id, UUID policyId, String policyNumber, String insurerName, String lineOfBusiness, LocalDate dueDate, BigDecimal amount,
                                     String state, LocalDate paidOn, BigDecimal paidAmount, String reference, String recordedName, long daysOverdue,
                                     String postingStatus, String journalNumber, String postingNote, int spreadMonths, int releasedMonths,
                                     String apBillNumber, String apBillStatus) {}

    public record PayRequest(@NotNull LocalDate paidOn, @NotNull BigDecimal paidAmount, @Size(max = 100) String reference) {}

    public record PremiumTotals(long overdueCount, BigDecimal overdueAmount, long dueSoonCount, BigDecimal dueSoonAmount, long next30Count, BigDecimal next30Amount) {}

    public record ReviewResponse(UUID id, LocalDate reviewedOn, BigDecimal previousSum, BigDecimal replacementCost, BigDecimal newSum, String source, String note,
                                 String reviewerName, Integer coverPercentAfter, Instant createdAt) {}

    public record ReviewRequest(@NotNull LocalDate reviewedOn, @NotNull BigDecimal replacementCost, BigDecimal newSumInsured, String source, @Size(max = 1000) String note) {}

    /** One row per policy in force: when its review is due, and how well the sum insured matches the last replacement cost on record. */
    public record ReviewDueRow(UUID policyId, String policyNumber, String insurerName, String lineOfBusiness, String assetReference, BigDecimal sumInsured,
                               LocalDate lastReviewedOn, BigDecimal lastReplacementCost, LocalDate dueOn, String state, Integer coverPercent, boolean underInsured) {}

    public record ReviewTotals(long overdue, long dueSoon, long underInsured) {}
}
