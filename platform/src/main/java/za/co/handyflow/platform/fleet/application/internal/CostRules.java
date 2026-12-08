package za.co.handyflow.platform.fleet.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** Small pure rules the cost report needs. No Spring, no database. */
public final class CostRules {

    private CostRules() {}

    /**
     * The part of a policy premium that falls inside [from, to]: the premium is spread evenly over the
     * days from policyStart to policyExpiry (both included), and only the days inside the period count.
     */
    public static BigDecimal prorate(BigDecimal premium, LocalDate start, LocalDate expiry, LocalDate from, LocalDate to) {
        if (premium == null || start == null || expiry == null || expiry.isBefore(start)) return BigDecimal.ZERO;
        LocalDate s = start.isAfter(from) ? start : from;
        LocalDate e = expiry.isBefore(to) ? expiry : to;
        if (e.isBefore(s)) return BigDecimal.ZERO;
        long policyDays = ChronoUnit.DAYS.between(start, expiry) + 1;
        long overlap = ChronoUnit.DAYS.between(s, e) + 1;
        return premium.multiply(BigDecimal.valueOf(overlap))
                .divide(BigDecimal.valueOf(policyDays), 2, RoundingMode.HALF_UP);
    }

    /** One stretch of a tyre sitting on a vehicle. */
    public record Span(UUID vehicleId, LocalDate fittedOn) {}

    /**
     * The vehicle a retread belongs to: the vehicle the tyre was last fitted to on or before the retread date.
     * Returns null when the tyre was never fitted before then (a spare retreaded from stock has no vehicle).
     */
    public static UUID vehicleForDate(List<Span> spans, LocalDate date) {
        Span best = null;
        for (Span s : spans) {
            if (s.fittedOn().isAfter(date)) continue;
            if (best == null || s.fittedOn().isAfter(best.fittedOn())) best = s;
        }
        return best == null ? null : best.vehicleId();
    }
}
