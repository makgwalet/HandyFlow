package za.co.handyflow.platform.admin.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Pure pricing rules for module tiers. The same rules serve every module, so no module needs its own billing engine.
 * Nothing here reads prices from anywhere: callers pass them in.
 */
public final class TierPricing {

    private TierPricing() {}

    public enum Period { MONTHLY, ANNUAL }

    public enum ChangeKind { NEW, UPGRADE, DOWNGRADE, SAME_TIER }

    public static ChangeKind classify(Integer currentSort, int newSort) {
        if (currentSort == null) return ChangeKind.NEW;
        if (newSort > currentSort) return ChangeKind.UPGRADE;
        if (newSort < currentSort) return ChangeKind.DOWNGRADE;
        return ChangeKind.SAME_TIER;
    }

    /**
     * When a change takes effect. An upgrade takes effect on the requested date.
     * A downgrade is controlled: it never takes effect before the end of the period already paid for.
     */
    public static LocalDate changeEffective(ChangeKind kind, LocalDate requested, LocalDate currentPeriodEnd) {
        if (kind == ChangeKind.DOWNGRADE && currentPeriodEnd != null && requested.isBefore(currentPeriodEnd)) {
            return currentPeriodEnd;
        }
        return requested;
    }

    /** Start of the billing period (calendar month for monthly, anniversary year for annual) holding the date. */
    public static LocalDate periodStart(Period period, LocalDate subscriptionStart, LocalDate on) {
        if (period == Period.MONTHLY) return on.withDayOfMonth(1);
        long years = ChronoUnit.YEARS.between(subscriptionStart, on);
        return subscriptionStart.plusYears(Math.max(years, 0));
    }

    /** Exclusive end of that period. */
    public static LocalDate periodEnd(Period period, LocalDate subscriptionStart, LocalDate on) {
        LocalDate start = periodStart(period, subscriptionStart, on);
        return period == Period.MONTHLY ? start.plusMonths(1) : start.plusYears(1);
    }

    /**
     * Charge for the unused part of the period when upgrading mid-period: the price difference only,
     * for the days remaining. Never negative.
     */
    public static BigDecimal prorateUpgrade(BigDecimal oldAmount, BigDecimal newAmount,
                                            LocalDate changeDate, LocalDate periodStart, LocalDate periodEnd) {
        if (oldAmount == null || newAmount == null) return BigDecimal.ZERO;
        long total = ChronoUnit.DAYS.between(periodStart, periodEnd);
        long remaining = ChronoUnit.DAYS.between(changeDate, periodEnd);
        if (total <= 0 || remaining <= 0) return BigDecimal.ZERO;
        BigDecimal diff = newAmount.subtract(oldAmount);
        if (diff.signum() <= 0) return BigDecimal.ZERO;
        return diff.multiply(BigDecimal.valueOf(remaining))
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    /** A base price plus a price for each unit above the included number. */
    public static BigDecimal withUnits(BigDecimal base, BigDecimal perUnit, Integer included, Integer quantity) {
        BigDecimal b = base == null ? BigDecimal.ZERO : base;
        if (perUnit == null || quantity == null) return b.setScale(2, RoundingMode.HALF_UP);
        long extra = Math.max(0, quantity - (included == null ? 0 : included));
        return b.add(perUnit.multiply(BigDecimal.valueOf(extra))).setScale(2, RoundingMode.HALF_UP);
    }
}
