package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Requests and responses for the lease ledger, billing runs and settings (PR-2). Amounts on charges are entered excluding VAT. */
public final class LedgerDtos {
    private LedgerDtos() {}

    public record ReceiptRequest(
            @NotNull @Positive BigDecimal amount,
            @NotNull LocalDate paidDate,
            @Size(max = 30) String method,
            @Size(max = 100) String reference,
            UUID bankAccountId,
            UUID chargeId) {}

    public record ChargeRequest(
            @NotBlank @Size(max = 20) String chargeType,
            @NotBlank @Size(max = 200) String description,
            @NotNull @Positive BigDecimal amount,
            @NotNull LocalDate dueDate,
            @Size(max = 10) String vatTreatment) {}

    public record CreditRequest(
            @NotNull UUID chargeId,
            @NotNull @Positive BigDecimal amount,
            @NotBlank @Size(max = 300) String reason) {}

    public record ReverseRequest(@NotBlank @Size(max = 300) String reason) {}

    public record RecurringChargeRequest(
            @NotBlank @Size(max = 20) String chargeType,
            @NotBlank @Size(max = 200) String description,
            @NotNull @Positive BigDecimal amount,
            @NotNull LocalDate startDate,
            LocalDate endDate,
            @Size(max = 10) String vatTreatment) {}

    public record RecurringChargeResponse(UUID id, UUID leaseId, String chargeType, String description, BigDecimal amount,
                                          String vatTreatment, LocalDate startDate, LocalDate endDate, boolean active) {}

    public record SettingsRequest(
            @NotNull @Min(0) @Max(60) Integer graceDays,
            @Size(max = 20) String arAccountCode,
            @Size(max = 20) String rentAccountCode,
            @Size(max = 20) String otherIncomeCode,
            @Size(max = 20) String vatAccountCode,
            @Size(max = 20) String depositAccountCode,
            @Size(max = 20) String depositInterestCode,
            Boolean autoBilling) {}

    public record SettingsResponse(int graceDays, String arAccountCode, String rentAccountCode, String otherIncomeCode,
                                   String vatAccountCode, String depositAccountCode, String depositInterestCode, boolean autoBilling) {}

    public record TxRow(UUID id, String type, String chargeType, LocalDate date, LocalDate dueDate, String description, String reference,
                        String method, BigDecimal excl, BigDecimal vat, BigDecimal amount, BigDecimal allocated, BigDecimal owing,
                        boolean reversed, String reason, String invoiceNumber, BigDecimal runningBalance) {}

    /** balance: positive = the tenant owes; owing = open charges; credit = money received but not yet matched; overdue = owing past due + grace. */
    public record LedgerResponse(UUID leaseId, BigDecimal balance, BigDecimal owing, BigDecimal credit, BigDecimal overdue, List<TxRow> rows) {}

    public record ReceiptResult(UUID receiptId, BigDecimal allocated, BigDecimal credit, List<UUID> chargeIds) {}

    public record BillingLine(UUID leaseId, String lessee, String unit, String chargeType, String description, BigDecimal excl,
                              BigDecimal vat, BigDecimal gross, LocalDate dueDate, String status, String note) {}

    public record BillingPreview(int year, int month, List<BillingLine> lines, int newCharges, int skipped,
                                 BigDecimal totalExcl, BigDecimal totalVat, BigDecimal totalGross) {}

    public record BillingRunResponse(UUID id, int year, int month, String status, int leasesSeen, int chargesMade, int skipped, int failed,
                                     BigDecimal totalAmount, List<String> failures) {}

    public record ArrearsRow(UUID leaseId, String lessee, String unit, String email, BigDecimal overdue, BigDecimal current,
                             long oldestDaysOverdue, String bucket) {}

    public record ReconciliationRow(String label, BigDecimal charges, BigDecimal receipts, BigDecimal credits, BigDecimal vat, BigDecimal open) {}

    public record TermResponse(LocalDate effectiveFrom, BigDecimal monthlyRent, String reason) {}
}
