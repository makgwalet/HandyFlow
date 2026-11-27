package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Leave for the bureau's clients' employees. Defaults are a simplified reading of the Basic Conditions of Employment Act
 * (annual 15 working days a year, sick leave 30 days in a three-year cycle shown as 10 a year, family responsibility 3 days)
 * and are meant to be changed per client. Days count Monday to Friday, less public holidays.
 */
public final class LeaveRules {
    private LeaveRules() {}

    public static final String REQUESTED = "REQUESTED";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String CANCELLED = "CANCELLED";

    public record DefaultType(String code, String name, BigDecimal daysPerYear) {}

    public static final List<DefaultType> DEFAULTS = List.of(
            new DefaultType("ANNUAL", "Annual leave", new BigDecimal("15")),
            new DefaultType("SICK", "Sick leave", new BigDecimal("10")),
            new DefaultType("FAMILY", "Family responsibility leave", new BigDecimal("3")));

    private static final Pattern CODE = Pattern.compile("^[A-Z0-9_]{2,20}$");
    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** Working days from start to end inclusive: Monday to Friday, not public holidays. */
    public static BigDecimal workingDays(LocalDate start, LocalDate end, Predicate<LocalDate> isHoliday) {
        int n = 0;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            DayOfWeek w = d.getDayOfWeek();
            if (w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY && !isHoliday.test(d)) n++;
        }
        return BigDecimal.valueOf(n).setScale(2);
    }

    /** Leave earned from the start date to {@code asOf}: a twelfth of the yearly days for each completed month. */
    public static BigDecimal accrued(BigDecimal daysPerYear, LocalDate startDate, LocalDate asOf) {
        if (daysPerYear == null || startDate == null || asOf == null || asOf.isBefore(startDate)) return BigDecimal.ZERO.setScale(2);
        Period p = Period.between(startDate, asOf);
        long months = p.toTotalMonths();
        return daysPerYear.multiply(BigDecimal.valueOf(months)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal balance(BigDecimal accrued, BigDecimal adjustments, BigDecimal taken) {
        return accrued.add(adjustments).subtract(taken);
    }

    public static boolean overBalance(BigDecimal balance, BigDecimal days) { return days.compareTo(balance) > 0; }

    public static boolean overlaps(LocalDate aStart, LocalDate aEnd, LocalDate bStart, LocalDate bEnd) {
        return !aStart.isAfter(bEnd) && !bStart.isAfter(aEnd);
    }

    public static String requestProblem(LocalDate start, LocalDate end, BigDecimal days, LocalDate today) {
        if (start == null || end == null) return "Say the first and last day of the leave.";
        if (end.isBefore(start)) return "The last day cannot be before the first day.";
        if (start.isBefore(today.minusDays(400))) return "That is too far back. Use a balance adjustment instead.";
        if (end.isAfter(start.plusDays(365))) return "Leave can span at most a year.";
        if (days == null || days.signum() <= 0) return "There are no working days in that range.";
        return null;
    }

    /** Why this request cannot be approved, or null. An over-balance request needs a reason. */
    public static String approveProblem(String status, boolean over, String note) {
        if (!REQUESTED.equals(status)) return "This request has already been decided.";
        if (over && (blank(note) || note.trim().length() < 5)) return "This is more than the balance. Say why it is allowed.";
        if (!blank(note) && note.trim().length() > 500) return "The note is at most 500 characters.";
        return null;
    }

    public static String rejectProblem(String status, String note) {
        if (!REQUESTED.equals(status)) return "This request has already been decided.";
        return noteProblem(note, "Say why it is rejected.");
    }

    public static String cancelProblem(String status, String note) {
        if (!REQUESTED.equals(status) && !APPROVED.equals(status)) return "This request is already " + status.toLowerCase() + ".";
        return noteProblem(note, "Say why it is cancelled.");
    }

    private static String noteProblem(String note, String message) {
        if (blank(note) || note.trim().length() < 5) return message;
        if (note.trim().length() > 500) return "The note is at most 500 characters.";
        return null;
    }

    public static String typeProblem(String code, String name, BigDecimal daysPerYear) {
        if (code == null || !CODE.matcher(code).matches()) return "The code is 2 to 20 capital letters, numbers or underscores.";
        if (blank(name) || name.trim().length() < 2 || name.trim().length() > 60) return "The name is 2 to 60 characters.";
        if (daysPerYear == null || daysPerYear.signum() < 0 || daysPerYear.compareTo(new BigDecimal("60")) > 0) return "Days a year must be between 0 and 60.";
        if (daysPerYear.scale() > 2) return "Days a year can have at most two decimals.";
        return null;
    }

    public static String adjustmentProblem(BigDecimal days, String reason) {
        if (days == null || days.signum() == 0) return "Enter the days to add or take off.";
        if (days.abs().compareTo(new BigDecimal("365")) > 0) return "That is too many days. Check it.";
        if (days.scale() > 2) return "Days can have at most two decimals.";
        return noteProblem(reason, "Say why the balance is being adjusted.");
    }
}
