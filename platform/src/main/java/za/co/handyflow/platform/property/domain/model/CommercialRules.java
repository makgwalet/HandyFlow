package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.time.temporal.ChronoUnit;

/** Money rules for commercial leases and late payment (PR-10). Pure. */
public final class CommercialRules {
    private CommercialRules() {}

    private static BigDecimal r2(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    /** Simple interest on {@code owing} at {@code ratePercentPa} for the days from {@code from} to {@code to}, both included. */
    public static BigDecimal interest(BigDecimal owing, BigDecimal ratePercentPa, LocalDate from, LocalDate to) {
        if (owing == null || ratePercentPa == null || owing.signum() <= 0 || ratePercentPa.signum() <= 0 || to.isBefore(from)) return BigDecimal.ZERO.setScale(2);
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return r2(owing.multiply(ratePercentPa).multiply(BigDecimal.valueOf(days)).divide(BigDecimal.valueOf(36500), 10, RoundingMode.HALF_UP));
    }

    /** A payment or credit against a charge, dated the day it was received. */
    public record Pay(LocalDate date, BigDecimal amount) {}

    /**
     * Interest on one charge that follows part payments: on each day from the first overdue day (due date + grace days + 1) to {@code end}, the balance is
     * the charge less what was paid on or before that day. A payment received on a day stops interest on that part from that day. Only days from {@code start} are counted,
     * so a month is charged once.
     */
    public static BigDecimal interestOnCharge(BigDecimal amount, LocalDate due, int graceDays, List<Pay> pays, BigDecimal ratePercentPa, LocalDate start, LocalDate end) {
        if (amount == null || ratePercentPa == null || ratePercentPa.signum() <= 0) return BigDecimal.ZERO.setScale(2);
        LocalDate from = due.plusDays(graceDays + 1L);
        if (from.isBefore(start)) from = start;
        BigDecimal balanceDays = BigDecimal.ZERO;
        for (LocalDate d = from; !d.isAfter(end); d = d.plusDays(1)) {
            BigDecimal paid = BigDecimal.ZERO;
            for (Pay p : pays) if (!p.date().isAfter(d)) paid = paid.add(p.amount());
            BigDecimal bal = amount.subtract(paid);
            if (bal.signum() > 0) balanceDays = balanceDays.add(bal);
        }
        return r2(balanceDays.multiply(ratePercentPa).divide(BigDecimal.valueOf(36500), 10, RoundingMode.HALF_UP));
    }

    /** In duplum: interest and fees together may never be more than the capital still owing. Returns how much more may be charged. */
    public static BigDecimal roomUnderDuplum(BigDecimal capitalOwing, BigDecimal interestAndFeesAlreadyCharged) {
        BigDecimal room = capitalOwing.subtract(interestAndFeesAlreadyCharged);
        return room.signum() < 0 ? BigDecimal.ZERO.setScale(2) : r2(room);
    }

    /** What to add to the bill for a month: interest plus the flat fee, held to the room under in duplum. Zero if nothing is overdue. */
    public static BigDecimal[] lateCharges(BigDecimal interest, BigDecimal flatFee, boolean anyOverdue, BigDecimal room) {
        BigDecimal fee = anyOverdue && flatFee != null && flatFee.signum() > 0 ? r2(flatFee) : BigDecimal.ZERO.setScale(2);
        BigDecimal i = r2(interest);
        BigDecimal i2 = r2(i.min(room));
        BigDecimal f2 = r2(fee.min(room.subtract(i2).max(BigDecimal.ZERO)));
        return new BigDecimal[]{i2, f2};
    }

    /** The tenant's share of the year's operating costs, less what was billed as estimates. Positive: tenant owes more. Negative: tenant is owed back. */
    public static BigDecimal opexTrueUp(BigDecimal actualCosts, BigDecimal sharePct, BigDecimal billedEstimates) {
        BigDecimal share = r2(actualCosts.multiply(sharePct).divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP));
        return r2(share.subtract(billedEstimates));
    }

    /** Turnover rent: the percentage of the year's turnover, less the base rent already charged. Never negative. */
    public static BigDecimal turnoverTopUp(BigDecimal totalTurnover, BigDecimal pct, BigDecimal baseRentCharged) {
        BigDecimal due = r2(totalTurnover.multiply(pct).divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP).subtract(baseRentCharged));
        return due.signum() < 0 ? BigDecimal.ZERO.setScale(2) : due;
    }
}
