package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/**
 * The rules for temp staffing: weeks run Monday to Sunday, hours are captured per day in quarter hours, hours over the weekly
 * threshold (45 by default, the ordinary limit in the Basic Conditions of Employment Act) are overtime, and an approved week is
 * worth hours x rate for the temp's pay and for the client's bill, with its own overtime multiplier on each side.
 * Sunday and public-holiday premiums are not worked out here: put the agreed premium into the multiplier, or the hours into notes.
 */
public final class RecAgencyTempRules {
    private RecAgencyTempRules() {}

    public static final BigDecimal MAX_DAY_HOURS = BigDecimal.valueOf(24);
    public static final BigDecimal QUARTER = new BigDecimal("0.25");
    public static final BigDecimal DEFAULT_OVERTIME_AFTER = BigDecimal.valueOf(45);
    public static final BigDecimal DEFAULT_MULTIPLIER = new BigDecimal("1.5");
    public static final BigDecimal MAX_RATE = BigDecimal.valueOf(10_000);

    public static final String CONFIRMED = "CONFIRMED", DISPUTED = "DISPUTED";
    public static final String DRAFT = "DRAFT", SUBMITTED = "SUBMITTED", APPROVED = "APPROVED", REJECTED = "REJECTED";

    /** Hours on Sundays and public holidays are listed apart: they are paid at their own premium and are not counted as weekly overtime. */
    public record Amounts(BigDecimal regularHours, BigDecimal overtimeHours, BigDecimal payAmount, BigDecimal billAmount,
                          BigDecimal sundayHours, BigDecimal holidayHours) {
        public Amounts(BigDecimal regularHours, BigDecimal overtimeHours, BigDecimal payAmount, BigDecimal billAmount) {
            this(regularHours, overtimeHours, payAmount, billAmount, BigDecimal.ZERO, BigDecimal.ZERO);
        }
    }

    /** Everything a week's pay and bill depend on. */
    public record Terms(BigDecimal payRate, BigDecimal billRate, BigDecimal overtimeAfter, BigDecimal overtimePayMult, BigDecimal overtimeBillMult,
                        BigDecimal sundayPayMult, BigDecimal sundayBillMult, BigDecimal holidayPayMult, BigDecimal holidayBillMult) {}

    public enum DayKind { NORMAL, SUNDAY, HOLIDAY }

    /** A public holiday (built in, or marked by the agency for that day) beats Sunday; Sunday beats a normal day. */
    public static DayKind kind(LocalDate day, boolean markedAsHoliday) {
        if (markedAsHoliday || RecAgencyPublicHolidays.isHoliday(day)) return DayKind.HOLIDAY;
        return day.getDayOfWeek() == DayOfWeek.SUNDAY ? DayKind.SUNDAY : DayKind.NORMAL;
    }

    /** Bit i of the mask (Monday = bit 0) marks day i as a public holiday. */
    public static boolean markedAt(int mask, int dayIndex) {
        return (mask & (1 << dayIndex)) != 0;
    }

    public static int maskOf(List<Boolean> days) {
        if (days == null) return 0;
        if (days.size() != 7) throw new IllegalArgumentException("Public holiday marks need seven days, Monday to Sunday");
        int m = 0;
        for (int i = 0; i < 7; i++) if (Boolean.TRUE.equals(days.get(i))) m |= 1 << i;
        return m;
    }

    public static LocalDate weekStart(LocalDate d) {
        return d.with(DayOfWeek.MONDAY);
    }

    /** Throws IllegalArgumentException when the rates or threshold make no sense. */
    public static void checkTerms(BigDecimal payRate, BigDecimal billRate, BigDecimal overtimeAfter, BigDecimal payMult, BigDecimal billMult) {
        if (payRate == null || payRate.signum() < 0 || payRate.compareTo(MAX_RATE) > 0) throw new IllegalArgumentException("Pay rate per hour must be between 0 and R10 000");
        if (billRate == null || billRate.signum() <= 0 || billRate.compareTo(MAX_RATE) > 0) throw new IllegalArgumentException("Bill rate per hour must be more than 0 and no more than R10 000");
        if (billRate.compareTo(payRate) < 0) throw new IllegalArgumentException("The bill rate is lower than the pay rate, so every hour would lose money. Check the rates");
        if (overtimeAfter == null || overtimeAfter.signum() <= 0 || overtimeAfter.compareTo(BigDecimal.valueOf(168)) > 0) throw new IllegalArgumentException("Overtime after must be between 1 and 168 hours a week");
        for (BigDecimal m : new BigDecimal[] { payMult, billMult }) {
            if (m == null || m.compareTo(BigDecimal.ONE) < 0 || m.compareTo(BigDecimal.valueOf(3)) > 0) throw new IllegalArgumentException("Overtime multipliers must be between 1 and 3");
        }
    }

    /** As {@link #checkTerms(BigDecimal, BigDecimal, BigDecimal, BigDecimal, BigDecimal)}, plus the Sunday and public-holiday multipliers. */
    public static void checkTerms(Terms t) {
        checkTerms(t.payRate(), t.billRate(), t.overtimeAfter(), t.overtimePayMult(), t.overtimeBillMult());
        for (BigDecimal m : new BigDecimal[] { t.sundayPayMult(), t.sundayBillMult(), t.holidayPayMult(), t.holidayBillMult() }) {
            if (m == null || m.compareTo(BigDecimal.ONE) < 0 || m.compareTo(BigDecimal.valueOf(3)) > 0) throw new IllegalArgumentException("Sunday and public holiday multipliers must be between 1 and 3");
        }
    }

    /** Seven values, Monday first, each 0 to 24 in quarter hours. */
    public static void checkHours(List<BigDecimal> hours) {
        if (hours == null || hours.size() != 7) throw new IllegalArgumentException("A timesheet needs seven days of hours, Monday to Sunday");
        for (BigDecimal h : hours) {
            if (h == null || h.signum() < 0 || h.compareTo(MAX_DAY_HOURS) > 0) throw new IllegalArgumentException("Hours for a day must be between 0 and 24");
            if (h.remainder(QUARTER).signum() != 0) throw new IllegalArgumentException("Hours are captured in quarter hours (0.25)");
        }
    }

    /** The first day with hours that falls outside the assignment's dates, or null when all fit. */
    public static LocalDate firstDayOutside(LocalDate weekStart, List<BigDecimal> hours, LocalDate start, LocalDate end) {
        for (int i = 0; i < 7; i++) {
            if (hours.get(i).signum() == 0) continue;
            LocalDate day = weekStart.plusDays(i);
            if (day.isBefore(start) || (end != null && day.isAfter(end))) return day;
        }
        return null;
    }

    public static BigDecimal total(List<BigDecimal> hours) {
        BigDecimal t = BigDecimal.ZERO;
        for (BigDecimal h : hours) t = t.add(h);
        return t;
    }

    /** A week with no Sunday or holiday premium: every day counts as a normal day. */
    public static Amounts amounts(List<BigDecimal> hours, BigDecimal payRate, BigDecimal billRate,
                                  BigDecimal overtimeAfter, BigDecimal payMult, BigDecimal billMult) {
        DayKind[] normal = new DayKind[7];
        java.util.Arrays.fill(normal, DayKind.NORMAL);
        return compute(normal, hours, new Terms(payRate, billRate, overtimeAfter, payMult, billMult, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE));
    }

    /**
     * What a week is worth. Hours on normal days up to the weekly threshold are regular, hours above it overtime. Hours on a Sunday are paid
     * and billed at the Sunday multiplier and on a public holiday at the holiday multiplier; they do not count towards the overtime threshold
     * (the premium already pays for them). {@code holidayMask} marks extra days as public holidays.
     */
    public static Amounts amountsFor(LocalDate weekStart, List<BigDecimal> hours, int holidayMask, Terms terms) {
        DayKind[] kinds = new DayKind[7];
        for (int i = 0; i < 7; i++) kinds[i] = kind(weekStart.plusDays(i), markedAt(holidayMask, i));
        return compute(kinds, hours, terms);
    }

    private static Amounts compute(DayKind[] kinds, List<BigDecimal> hours, Terms t) {
        BigDecimal normal = BigDecimal.ZERO, sunday = BigDecimal.ZERO, holiday = BigDecimal.ZERO;
        for (int i = 0; i < 7; i++) {
            switch (kinds[i]) {
                case SUNDAY -> sunday = sunday.add(hours.get(i));
                case HOLIDAY -> holiday = holiday.add(hours.get(i));
                default -> normal = normal.add(hours.get(i));
            }
        }
        BigDecimal overtime = normal.subtract(t.overtimeAfter()).max(BigDecimal.ZERO);
        BigDecimal regular = normal.subtract(overtime);
        BigDecimal pay = regular.multiply(t.payRate())
                .add(overtime.multiply(t.payRate()).multiply(t.overtimePayMult()))
                .add(sunday.multiply(t.payRate()).multiply(t.sundayPayMult()))
                .add(holiday.multiply(t.payRate()).multiply(t.holidayPayMult()));
        BigDecimal bill = regular.multiply(t.billRate())
                .add(overtime.multiply(t.billRate()).multiply(t.overtimeBillMult()))
                .add(sunday.multiply(t.billRate()).multiply(t.sundayBillMult()))
                .add(holiday.multiply(t.billRate()).multiply(t.holidayBillMult()));
        return new Amounts(regular, overtime, pay.setScale(2, RoundingMode.HALF_UP), bill.setScale(2, RoundingMode.HALF_UP), sunday, holiday);
    }

    /** The one-line description on a temp invoice: the weeks covered and each temp's hours, cut to fit the 500-character limit. */
    public static String invoiceDescription(LocalDate firstWeekStart, LocalDate lastWeekStart, java.util.Map<String, BigDecimal> hoursByTemp) {
        var fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH);
        StringBuilder sb = new StringBuilder("Temp staffing, ").append(firstWeekStart.format(fmt)).append(" to ").append(lastWeekStart.plusDays(6).format(fmt)).append(": ");
        boolean first = true;
        for (var e : hoursByTemp.entrySet()) {
            if (!first) sb.append(", ");
            first = false;
            sb.append(e.getKey()).append(" (").append(e.getValue().stripTrailingZeros().toPlainString()).append(" h)");
        }
        String s = sb.toString();
        return s.length() <= 500 ? s : s.substring(0, 497).trim() + "...";
    }

    public static boolean editable(String status) {
        return DRAFT.equals(status) || REJECTED.equals(status);
    }
}
