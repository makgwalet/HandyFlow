package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

/**
 * Leave rules as pure functions. Based on the Basic Conditions of Employment Act for a five-day week:
 * annual leave accrues at one day for every 17 days worked (15 working days a year at most); sick leave is 30 days in a
 * 36-month cycle, and in the first six months one day for every 26 days worked; family responsibility leave is 3 days a
 * year after four months of service. Maternity, paternity and unpaid leave have no balance to check; study and parental leave are
 * granted by HR as days on the balance (for parental leave, the employee's share once the parents have agreed it).
 */
public final class LeaveRules {

    private LeaveRules() {}

    public static final String ANNUAL = "ANNUAL", SICK = "SICK", FAMILY = "FAMILY_RESPONSIBILITY", MATERNITY = "MATERNITY",
            PATERNITY = "PATERNITY", UNPAID = "UNPAID", STUDY = "STUDY", PARENTAL = "PARENTAL";
    public static final List<String> TYPES = List.of(ANNUAL, SICK, FAMILY, MATERNITY, PATERNITY, STUDY, PARENTAL, UNPAID);
    /** Types whose requests are checked against a balance. */
    public static final Set<String> CAPPED = Set.of(ANNUAL, SICK, FAMILY, STUDY, PARENTAL);

    public static final String OPENING = "OPENING", ACCRUAL = "ACCRUAL", CARRY_FORWARD = "CARRY_FORWARD", ADJUSTMENT = "ADJUSTMENT",
            RESERVED = "RESERVED", RELEASED = "RELEASED", TAKEN = "TAKEN", REVERSAL = "REVERSAL",
            EXPIRY = "EXPIRY";

    public static final BigDecimal ANNUAL_PER_YEAR = new BigDecimal("15");
    public static final BigDecimal SICK_PER_CYCLE = new BigDecimal("30");
    public static final BigDecimal FAMILY_PER_YEAR = new BigDecimal("3");
    private static final BigDecimal HALF = new BigDecimal("0.5");

    public static boolean isKnown(String type) { return type != null && TYPES.contains(type); }
    public static boolean isCapped(String type) { return CAPPED.contains(type); }

    // ── Days ────────────────────────────────────────────────────────────────────────────────────

    /** Monday to Friday, public holidays left out. */
    public static List<LocalDate> workingDays(LocalDate from, LocalDate to, Set<LocalDate> holidays) {
        List<LocalDate> out = new ArrayList<>();
        if (from == null || to == null || to.isBefore(from)) return out;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) if (isWeekday(d) && !holidays.contains(d)) out.add(d);
        return out;
    }

    /** Monday to Friday between two dates inclusive, holidays included: days that count as worked for accrual. */
    public static int weekdays(LocalDate from, LocalDate to) {
        int n = 0;
        if (from == null || to == null) return 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) if (isWeekday(d)) n++;
        return n;
    }

    private static boolean isWeekday(LocalDate d) {
        DayOfWeek w = d.getDayOfWeek();
        return w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY;
    }

    /** Working days on the given weekdays, public holidays left out. Used when a company counts leave days from each person's work schedule. */
    public static List<LocalDate> workingDays(LocalDate from, LocalDate to, Set<LocalDate> holidays, Set<DayOfWeek> workDays) {
        List<LocalDate> out = new ArrayList<>();
        if (from == null || to == null || to.isBefore(from) || workDays == null || workDays.isEmpty()) return out;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) if (workDays.contains(d.getDayOfWeek()) && !holidays.contains(d)) out.add(d);
        return out;
    }

    /** Days a request uses, by year of each day, so a request over a year end is charged to both years. */
    public static SortedMap<Integer, BigDecimal> daysByYear(List<LocalDate> days, boolean halfDay) {
        SortedMap<Integer, BigDecimal> m = new TreeMap<>();
        for (LocalDate d : days) m.merge(d.getYear(), halfDay ? HALF : BigDecimal.ONE, BigDecimal::add);
        return m;
    }

    public static BigDecimal totalDays(List<LocalDate> days, boolean halfDay) {
        return halfDay ? (days.isEmpty() ? BigDecimal.ZERO : HALF) : BigDecimal.valueOf(days.size());
    }

    // ── Entitlement ─────────────────────────────────────────────────────────────────────────────

    /**
     * Annual leave earned in a calendar year by a date: one day for every 17 weekdays from the later of the start of
     * employment, the start of the ledger and 1 January, up to 15. Rounded down to two decimals.
     */
    public static BigDecimal annualEarned(LocalDate employmentStart, LocalDate ledgerStart, int year, LocalDate asOf) {
        return annualEarned(employmentStart, ledgerStart, year, asOf, ANNUAL_PER_YEAR);
    }

    /** As above for an entitlement of {@code annualDays} a year: earned at the same pace, scaled, up to that figure. 15 gives the rule above. */
    public static BigDecimal annualEarned(LocalDate employmentStart, LocalDate ledgerStart, int year, LocalDate asOf, BigDecimal annualDays) {
        LocalDate from = latest(employmentStart, ledgerStart, LocalDate.of(year, 1, 1));
        LocalDate to = asOf.isAfter(LocalDate.of(year, 12, 31)) ? LocalDate.of(year, 12, 31) : asOf;
        if (to.isBefore(from)) return BigDecimal.ZERO;
        return LeaveEntitlementRules.annualEarned(weekdays(from, to), annualDays);
    }

    /** One line of the leave ledger, as far as working out what is owing needs it. Days taken are negative, as in the ledger. */
    public record Line(String kind, BigDecimal days) {}

    /**
     * Annual leave still owing at the end of employment, to be paid out (BCEA section 40). Lines are the ledger entries of the year of the
     * leaving date, dated up to the leaving date. What was earned is the larger of what the ledger shows and what the rule says was earned by
     * that date, so an accrual posted later than the leaving date (the ledger is topped up whenever someone opens it) is not missed and one
     * posted for days after it is not counted. Reservations are ignored: they are leave asked for, not leave taken. Carried leave that expired under the company policy is already off the balance. A negative balance, leave
     * taken in advance, pays nothing; it is not taken off the pay here.
     */
    public static BigDecimal annualOwing(List<Line> lines, BigDecimal earnedToLeavingDate) {
        BigDecimal owing = leavingBalance(lines, earnedToLeavingDate);
        return owing.signum() <= 0 ? BigDecimal.ZERO : owing.setScale(2, RoundingMode.DOWN);
    }

    /**
     * The other side of {@link #annualOwing}: days of annual leave taken in advance that the employee had not yet earned on the leaving date,
     * so the balance is below zero. Zero when the balance is not negative. Rounded down, in the employee's favour.
     */
    public static BigDecimal annualAdvance(List<Line> lines, BigDecimal earnedToLeavingDate) {
        BigDecimal balance = leavingBalance(lines, earnedToLeavingDate);
        return balance.signum() >= 0 ? BigDecimal.ZERO : balance.negate().setScale(2, RoundingMode.DOWN);
    }

    private static BigDecimal leavingBalance(List<Line> lines, BigDecimal earnedToLeavingDate) {
        BigDecimal accrued = BigDecimal.ZERO, other = BigDecimal.ZERO, taken = BigDecimal.ZERO;
        for (Line l : lines) {
            switch (l.kind()) {
                case ACCRUAL, OPENING -> accrued = accrued.add(l.days());
                case CARRY_FORWARD, ADJUSTMENT, EXPIRY -> other = other.add(l.days());
                case TAKEN, REVERSAL -> taken = taken.subtract(l.days());
                default -> { }
            }
        }
        BigDecimal earned = accrued.max(earnedToLeavingDate == null ? BigDecimal.ZERO : earnedToLeavingDate);
        return earned.add(other).subtract(taken);
    }

    /** Family responsibility leave: 3 days a year once four months of service are complete. */
    public static BigDecimal familyEarned(LocalDate employmentStart, int year, LocalDate asOf) {
        return familyEarned(employmentStart, year, asOf, FAMILY_PER_YEAR);
    }

    public static BigDecimal familyEarned(LocalDate employmentStart, int year, LocalDate asOf, BigDecimal familyDays) {
        LocalDate eligible = employmentStart.plusMonths(4);
        LocalDate yearEnd = LocalDate.of(year, 12, 31);
        if (asOf.isBefore(eligible) || eligible.isAfter(yearEnd) || asOf.getYear() < year) return BigDecimal.ZERO;
        return familyDays;
    }

    public record Cycle(LocalDate from, LocalDate to) {
        public boolean contains(LocalDate d) { return !d.isBefore(from) && !d.isAfter(to); }
    }

    /** The 36-month sick leave cycle that contains the date, counted from the start of employment. */
    public static Cycle sickCycle(LocalDate employmentStart, LocalDate date) {
        if (date.isBefore(employmentStart)) return new Cycle(employmentStart, employmentStart.plusMonths(36).minusDays(1));
        int k = 0;
        while (!date.isBefore(employmentStart.plusMonths(36L * (k + 1)))) k++;
        return new Cycle(employmentStart.plusMonths(36L * k), employmentStart.plusMonths(36L * (k + 1)).minusDays(1));
    }

    /**
     * Sick leave earned in the cycle by a date. In the first six months of employment one day for every 26 days worked;
     * from then on the full 30 days for the cycle (days taken earlier in the cycle count against it). Later cycles start
     * with 30.
     */
    public static BigDecimal sickEarned(LocalDate employmentStart, LocalDate asOf) {
        return sickEarned(employmentStart, asOf, SICK_PER_CYCLE);
    }

    public static BigDecimal sickEarned(LocalDate employmentStart, LocalDate asOf, BigDecimal sickDays) {
        Cycle c = sickCycle(employmentStart, asOf);
        boolean firstCycle = c.from().equals(employmentStart);
        if (firstCycle && asOf.isBefore(employmentStart.plusMonths(6))) {
            return LeaveEntitlementRules.sickEarnedFirstSixMonths(weekdays(employmentStart, asOf), sickDays);
        }
        return sickDays;
    }

    // ── Requests ────────────────────────────────────────────────────────────────────────────────

    /** @return why the request cannot be made, or null. Balance is checked separately. */
    public static String requestProblem(String type, LocalDate start, LocalDate end, boolean halfDay, int workingDayCount,
                                        LocalDate employmentStart, String employeeStatus, LocalDate today) {
        if (!isKnown(type)) return "Choose a leave type.";
        if (start == null || end == null) return "Enter the first and last day of the leave.";
        if (end.isBefore(start)) return "The last day is before the first day.";
        if (halfDay && !start.equals(end)) return "A half day can only be one day.";
        if (!"ACTIVE".equals(employeeStatus)) return "Leave can only be requested for an employee who is currently active.";
        if (start.isBefore(employmentStart)) return "The leave starts before the employee's start date.";
        if (end.isAfter(start.plusDays(365))) return "A leave request can cover at most a year.";
        if (start.isAfter(today.plusDays(400))) return "That is too far ahead to request.";
        if (workingDayCount == 0) return "There is no working day in that period (weekends and public holidays are not leave days).";
        if (ANNUAL.equals(type) || STUDY.equals(type)) {
            if (start.getYear() < today.getYear()) return "Leave cannot start in a year that has closed. Ask HR to record an adjustment.";
        } else if (start.isBefore(today.minusDays(90))) {
            return "Leave cannot start more than 90 days ago. Ask HR to record an adjustment.";
        }
        return null;
    }

    /** More than two consecutive working days of sick leave needs a medical certificate (BCEA section 23). */
    public static boolean certificateExpected(String type, int workingDayCount) {
        return SICK.equals(type) && workingDayCount > 2;
    }

    public static boolean overlaps(LocalDate aStart, LocalDate aEnd, LocalDate bStart, LocalDate bEnd) {
        return !aEnd.isBefore(bStart) && !bEnd.isBefore(aStart);
    }

    private static LocalDate latest(LocalDate... ds) {
        LocalDate r = ds[0];
        for (LocalDate d : ds) if (d.isAfter(r)) r = d;
        return r;
    }
}
