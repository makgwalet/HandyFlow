package za.co.handyflow.platform.pos.dto;
import java.math.BigDecimal;
public record PosSettingsResponse(
        BigDecimal cashVarianceToleranceAmount,
        BigDecimal cashVarianceTolerancePct,
        BigDecimal cashVarianceCriticalAmount,
        BigDecimal cashVarianceCriticalPct,
        boolean enforcePriceControl,
        boolean accurateCashUp,
        String glCashAccountCode,
        String glRevenueAccountCode,
        String glVatAccountCode,
        boolean netRefundsInLedger,
        boolean enforceRefundLimit,
        BigDecimal maxRefundWithoutManager,
        BigDecimal maxDiscountPctWithoutOverride,
        boolean storeReceipts
) {}