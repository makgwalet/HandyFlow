package za.co.handyflow.platform.fuel.dto;

import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

public final class DipToleranceDtos {
    private DipToleranceDtos() {}

    /** Any value null means that limit is not set. */
    public record Setting(BigDecimal toleranceLitres, BigDecimal tolerancePct, BigDecimal smsLitres, BigDecimal smsPct) {}

    public record SaveRequest(@PositiveOrZero BigDecimal toleranceLitres, @PositiveOrZero BigDecimal tolerancePct,
                              @PositiveOrZero BigDecimal smsLitres, @PositiveOrZero BigDecimal smsPct) {}
}
