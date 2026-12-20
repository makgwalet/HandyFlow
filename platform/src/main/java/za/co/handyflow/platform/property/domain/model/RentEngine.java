package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The rent maths, free of Spring and the database so every rule can be tested on its own.
 * Rules: R-LSE-05 (payment day 29-31), R-BIL-03 (pro-rata), R-BIL-04 (due date), R-ESC-02/03/06 (escalation),
 * R-ALC-02/03 (allocation), R-ARR-01 (overdue), R-VAT-02/04 (VAT). Money is rounded half-up to cents.
 */
public final class RentEngine {
    private RentEngine() {}

    public static BigDecimal money(BigDecimal v) {
        return v == null ? BigDecimal.ZERO.setScale(2) : v.setScale(2, RoundingMode.HALF_UP);
    }

    /** Payment day 29-31 means the last day of a shorter month. */
    public static LocalDate dueDate(int year, int month, int paymentDay) {
        YearMonth ym = YearMonth.of(year, month);
        int day = Math.max(1, Math.min(paymentDay, ym.lengthOfMonth()));
        return ym.atDay(day);
    }

    /**
     * The part of a month's amount for the days the lease covers: amount x days occupied / days in month.
     * {@code from} and {@code to} are the first and last day of occupation (to may be null = to month end).
     */
    public static BigDecimal proRata(BigDecimal amount, int year, int month, LocalDate from, LocalDate to) {
        YearMonth ym = YearMonth.of(year, month);
        LocalDate first = ym.atDay(1), last = ym.atEndOfMonth();
        LocalDate a = from == null || from.isBefore(first) ? first : from;
        LocalDate b = to == null || to.isAfter(last) ? last : to;
        if (b.isBefore(a)) return money(BigDecimal.ZERO);
        long days = ChronoUnit.DAYS.between(a, b) + 1;
        if (days >= ym.lengthOfMonth()) return money(amount);
        return amount.multiply(BigDecimal.valueOf(days)).divide(BigDecimal.valueOf(ym.lengthOfMonth()), 2, RoundingMode.HALF_UP);
    }

    /** True when the lease runs on at least one day of the month. */
    public static boolean coversMonth(LocalDate start, LocalDate end, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        if (start != null && start.isAfter(ym.atEndOfMonth())) return false;
        return end == null || !end.isBefore(ym.atDay(1));
    }

    // ── Rent terms and escalation ───────────────────────────────────────────

    public record Term(LocalDate effectiveFrom, BigDecimal rent) {}

    /** The rent in force on the first day of the period: the latest term effective on or before it, else the fallback. */
    public static BigDecimal rentFor(List<Term> terms, LocalDate periodStart, BigDecimal fallback) {
        Term best = null;
        for (Term t : terms) {
            if (!t.effectiveFrom().isAfter(periodStart) && (best == null || t.effectiveFrom().isAfter(best.effectiveFrom()))) best = t;
        }
        return best != null ? best.rent() : fallback;
    }

    public record Escalation(LocalDate effectiveFrom, BigDecimal newRent) {}

    /**
     * Anniversary escalations not yet applied, up to and including the month of {@code asOf}. One step per anniversary, compounding
     * from the rent in force before it (R-ESC-06). A new rent takes effect on the first day of the anniversary month.
     * {@code existing} must include the opening term.
     */
    public static List<Escalation> escalationsDue(LocalDate leaseStart, BigDecimal ratePercent, List<Term> existing, LocalDate asOf) {
        if (ratePercent == null || ratePercent.signum() <= 0) return new ArrayList<>();
        return escalationsDue(leaseStart, (n, effective) -> ratePercent, existing, asOf);
    }

    /** Gives the increase (percent) for the n-th anniversary that takes effect on the given date, or null when it is not known yet (for example no CPI figure). */
    @FunctionalInterface
    public interface RateSource { BigDecimal rateFor(int anniversary, LocalDate effective); }

    /**
     * Same as above, but each anniversary can have its own rate (stepped leases) or one looked up from a table (CPI).
     * A null rate means "not known yet": that anniversary is left for later and nothing after it is applied, so the order of increases is never broken.
     * A zero rate is a step with no increase and is recorded as no change.
     */
    public static List<Escalation> escalationsDue(LocalDate leaseStart, RateSource rates, List<Term> existing, LocalDate asOf) {
        List<Escalation> out = new ArrayList<>();
        if (leaseStart == null || rates == null || existing.isEmpty()) return out;
        List<Term> terms = new ArrayList<>(existing);
        for (int n = 1; n <= 60; n++) {
            LocalDate anniversary = leaseStart.plusYears(n);
            LocalDate effective = anniversary.withDayOfMonth(1);
            if (effective.isAfter(asOf)) break;
            final LocalDate eff = effective;
            if (terms.stream().anyMatch(t -> !t.effectiveFrom().isBefore(eff))) continue;   // already applied (or a manual change since)
            BigDecimal pct = rates.rateFor(n, effective);
            if (pct == null) break;                       // not known yet: wait
            if (pct.signum() <= 0) continue;              // no increase this year
            BigDecimal factor = BigDecimal.ONE.add(pct.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
            BigDecimal before = rentFor(terms, effective.minusDays(1), terms.get(0).rent());
            BigDecimal next = money(before.multiply(factor));
            Term t = new Term(effective, next);
            terms.add(t);
            out.add(new Escalation(effective, next));
        }
        return out;
    }

    // ── VAT ─────────────────────────────────────────────────────────────────

    /** VAT on an amount excluding VAT, at the platform rate. Zero when the charge is exempt. */
    public static BigDecimal vat(BigDecimal excl, BigDecimal ratePercent, boolean standardRated) {
        if (!standardRated || ratePercent == null) return money(BigDecimal.ZERO);
        return money(excl.multiply(ratePercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
    }

    // ── Allocation ──────────────────────────────────────────────────────────

    public record Open(UUID id, LocalDate due, String chargeType, BigDecimal owing) {}
    public record Part(UUID chargeId, BigDecimal amount) {}
    public record Allocation(List<Part> parts, BigDecimal credit) {}

    private static int rank(String type) {
        return switch (type == null ? "" : type) { case "DEPOSIT" -> 0; case "RENT" -> 1; default -> 2; };
    }

    /**
     * Pays the oldest due charge first; on the same date deposit, then rent, then the rest. A charge named in {@code first} is paid
     * before the others (the screen's "pay this month"). Whatever is left over is a credit.
     */
    public static Allocation allocate(List<Open> open, BigDecimal amount, UUID first) {
        List<Open> order = new ArrayList<>(open);
        order.sort(Comparator.<Open, Integer>comparing(o -> o.id().equals(first) ? 0 : 1)
                .thenComparing(Open::due).thenComparing(o -> rank(o.chargeType())));
        BigDecimal left = money(amount);
        List<Part> parts = new ArrayList<>();
        for (Open o : order) {
            if (left.signum() <= 0) break;
            if (o.owing().signum() <= 0) continue;
            BigDecimal pay = money(left.min(o.owing()));
            parts.add(new Part(o.id(), pay));
            left = left.subtract(pay);
        }
        return new Allocation(parts, left);
    }

    /** A charge is overdue once due date + grace days has passed. Not-yet-due charges are current, never arrears (R-ARR-02). */
    public static boolean overdue(LocalDate due, int graceDays, LocalDate today) {
        return due != null && today.isAfter(due.plusDays(Math.max(0, graceDays)));
    }

    /** Whole days past the grace-adjusted due date; zero when not overdue. */
    public static long daysOverdue(LocalDate due, int graceDays, LocalDate today) {
        return overdue(due, graceDays, today) ? ChronoUnit.DAYS.between(due.plusDays(Math.max(0, graceDays)), today) : 0;
    }

    /** Ageing bucket by days past due: CURRENT, D1_30, D31_60, D61_90, D90_PLUS. */
    public static String bucket(LocalDate due, LocalDate today) {
        long d = ChronoUnit.DAYS.between(due, today);
        if (d <= 0) return "CURRENT";
        if (d <= 30) return "D1_30";
        if (d <= 60) return "D31_60";
        if (d <= 90) return "D61_90";
        return "D90_PLUS";
    }
}
