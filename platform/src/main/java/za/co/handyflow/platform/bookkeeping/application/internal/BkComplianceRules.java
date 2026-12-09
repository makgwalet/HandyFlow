package za.co.handyflow.platform.bookkeeping.application.internal;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Pure rules for the compliance calendar. The practice enters the due day; a day past the end of a short month falls on
 * that month's last day. Calendar days only: weekends and public holidays are not moved. No framework.
 */
public final class BkComplianceRules {

    private BkComplianceRules() {}

    public static final Set<String> FREQUENCIES = Set.of("MONTHLY", "QUARTERLY", "ANNUAL", "ONCE");
    public static final int DUE_SOON_DAYS = 7;

    /** Null when the item can be saved. */
    public static String itemProblem(String name, String frequency, Integer dueDay, Integer anchorMonth, LocalDate dueDate) {
        if (name == null || name.trim().length() < 2) return "Give the deadline a name.";
        if (frequency == null || !FREQUENCIES.contains(frequency)) return "Choose how often it falls due.";
        if ("ONCE".equals(frequency)) return dueDate == null ? "Choose the date it is due." : null;
        if (dueDay == null || dueDay < 1 || dueDay > 31) return "The due day must be between 1 and 31.";
        if (!"MONTHLY".equals(frequency) && (anchorMonth == null || anchorMonth < 1 || anchorMonth > 12)) return "Choose the month it falls in.";
        return null;
    }

    /** Every due date of an item from {@code from} to {@code to}, both included. */
    public static List<LocalDate> occurrences(String frequency, Integer dueDay, Integer anchorMonth, LocalDate dueDate, LocalDate from, LocalDate to) {
        List<LocalDate> out = new ArrayList<>();
        if ("ONCE".equals(frequency)) {
            if (dueDate != null && !dueDate.isBefore(from) && !dueDate.isAfter(to)) out.add(dueDate);
            return out;
        }
        if (dueDay == null) return out;
        for (YearMonth ym = YearMonth.from(from); !ym.isAfter(YearMonth.from(to)); ym = ym.plusMonths(1)) {
            boolean falls = switch (frequency) {
                case "MONTHLY" -> true;
                case "QUARTERLY" -> anchorMonth != null && Math.floorMod(ym.getMonthValue() - anchorMonth, 3) == 0;
                case "ANNUAL" -> anchorMonth != null && ym.getMonthValue() == anchorMonth;
                default -> false;
            };
            if (!falls) continue;
            LocalDate d = ym.atDay(Math.min(dueDay, ym.lengthOfMonth()));
            if (!d.isBefore(from) && !d.isAfter(to)) out.add(d);
        }
        return out;
    }

    public static String state(LocalDate due, LocalDate today, boolean done) {
        if (done) return "DONE";
        if (due.isBefore(today)) return "OVERDUE";
        return !due.isAfter(today.plusDays(DUE_SOON_DAYS)) ? "DUE_SOON" : "UPCOMING";
    }
}
