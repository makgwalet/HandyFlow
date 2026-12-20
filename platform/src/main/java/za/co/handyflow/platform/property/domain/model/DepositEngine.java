package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Deposit interest, settlement and refund deadlines (Rental Housing Act s5; R-DEP-03, 05..07, 09). The interest belongs to the tenant.
 * Interest accrues daily on the held amount plus interest already added (actual/365), at the rate in force that day, and is added each
 * month end, so it compounds monthly.
 */
public final class DepositEngine {
    private DepositEngine() {}

    public record Rate(LocalDate from, BigDecimal annualPercent) {}
    /** A positive amount is money received into the deposit; a negative amount is money taken out (deduction or refund). */
    public record Flow(LocalDate date, BigDecimal amount) {}
    public record Month(YearMonth month, BigDecimal ratePercent, BigDecimal interest, BigDecimal closing) {}

    private static BigDecimal rateOn(List<Rate> rates, LocalDate d) {
        BigDecimal best = BigDecimal.ZERO;
        LocalDate bestFrom = null;
        for (Rate r : rates) {
            if (!r.from().isAfter(d) && (bestFrom == null || r.from().isAfter(bestFrom))) { best = r.annualPercent(); bestFrom = r.from(); }
        }
        return best;
    }

    /** Month by month from the first receipt to {@code to}. The last month is partial when {@code to} is not a month end. */
    public static List<Month> interest(List<Flow> flows, List<Rate> rates, LocalDate to) {
        List<Month> out = new ArrayList<>();
        if (flows.isEmpty()) return out;
        List<Flow> sorted = new ArrayList<>(flows);
        sorted.sort(Comparator.comparing(Flow::date));
        LocalDate day = sorted.get(0).date();
        BigDecimal principal = BigDecimal.ZERO, capitalised = BigDecimal.ZERO, accrued = BigDecimal.ZERO, monthInterest = BigDecimal.ZERO;
        int next = 0;
        while (!day.isAfter(to)) {
            while (next < sorted.size() && !sorted.get(next).date().isAfter(day)) principal = principal.add(sorted.get(next++).amount());
            BigDecimal bearing = principal.add(capitalised);
            if (bearing.signum() > 0) {
                accrued = accrued.add(bearing.multiply(rateOn(rates, day)).divide(BigDecimal.valueOf(36500), 10, RoundingMode.HALF_UP));
            }
            boolean monthEnd = day.equals(YearMonth.from(day).atEndOfMonth()) || day.equals(to);
            if (monthEnd) {
                BigDecimal interest = accrued.setScale(2, RoundingMode.HALF_UP);
                capitalised = capitalised.add(interest);
                out.add(new Month(YearMonth.from(day), rateOn(rates, day), interest, principal.add(capitalised).setScale(2, RoundingMode.HALF_UP)));
                accrued = BigDecimal.ZERO;
            }
            day = day.plusDays(1);
        }
        return out;
    }

    public static BigDecimal totalInterest(List<Month> months) {
        return months.stream().map(Month::interest).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    }

    /** What the deposit pays out. Deductions above what is held (plus interest) are capped; the rest is a debt for the lease ledger (R-DEP-09). */
    public record Settlement(BigDecimal applied, BigDecimal shortfall, BigDecimal refund) {}

    public static Settlement settle(BigDecimal held, BigDecimal interest, BigDecimal deductions) {
        BigDecimal pot = held.add(interest).setScale(2, RoundingMode.HALF_UP);
        BigDecimal wanted = deductions.setScale(2, RoundingMode.HALF_UP);
        BigDecimal applied = wanted.min(pot);
        return new Settlement(applied, wanted.subtract(applied), pot.subtract(applied));
    }

    /**
     * The date the refund is due. Tenant did not attend the outgoing inspection: 21 days after the lease ends (R-DEP-07). No amounts owing:
     * 7 days after it ends (R-DEP-05). Deductions: 14 days after the unit is restored, or after the lease ends when no restoration date is
     * recorded (R-DEP-06).
     */
    public static LocalDate refundDeadline(LocalDate leaseEnd, boolean hasDeductions, LocalDate restoredOn, boolean tenantAttended) {
        if (!tenantAttended) return leaseEnd.plusDays(21);
        if (hasDeductions) return (restoredOn != null ? restoredOn : leaseEnd).plusDays(14);
        return leaseEnd.plusDays(7);
    }
}
