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
        Boolean enforceRefundLimit,
        @DecimalMin("0.00") BigDecimal maxRefundWithoutManager,
        @DecimalMin("0.00") @jakarta.validation.constraints.DecimalMax("100.00") BigDecimal maxDiscountPctWithoutOverride
) {}