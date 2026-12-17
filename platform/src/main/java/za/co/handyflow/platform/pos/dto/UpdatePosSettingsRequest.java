package za.co.handyflow.platform.pos.dto;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
public record UpdatePosSettingsRequest(
        @DecimalMin("0.00") BigDecimal cashVarianceToleranceAmount,
        @DecimalMin("0.00") BigDecimal cashVarianceTolerancePct,
        @DecimalMin("0.00") BigDecimal cashVarianceCriticalAmount,
        @DecimalMin("0.00") BigDecimal cashVarianceCriticalPct,
        Boolean enforcePriceControl,
        Boolean accurateCashUp,
        @jakarta.validation.constraints.Size(max = 20) String glCashAccountCode,
        @jakarta.validation.constraints.Size(max = 20) String glRevenueAccountCode,
        @jakarta.validation.constraints.Size(max = 20) String glVatAccountCode,
        Boolean netRefundsInLedger,
        Boolean enforceRefundLimit,
        @DecimalMin("0.00") BigDecimal maxRefundWithoutManager,
        @DecimalMin("0.00") @jakarta.validation.constraints.DecimalMax("100.00") BigDecimal maxDiscountPctWithoutOverride,
        Boolean storeReceipts,
        Boolean allowNegativeStock,
        Boolean recordPayments,
        Boolean cashMovements,
        Boolean exchanges,
        Boolean restrictVoucherTender,
        Boolean autoRetryPosting,
        @jakarta.validation.constraints.Min(1) Integer autoRetryMaxAttempts,
        @jakarta.validation.constraints.Min(1) Integer autoRetryGapMinutes,
        Boolean journalOnShiftDate,
        Boolean useCompanyVat,
        Boolean pricesIncludeVat,
        Boolean requireCustomerForAccount,
        Boolean invoiceAccountSales
) {}