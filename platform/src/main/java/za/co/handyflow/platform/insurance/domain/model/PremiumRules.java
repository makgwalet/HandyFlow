package za.co.handyflow.platform.insurance.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Pure rules for premium instalments and the yearly sum-insured review. No database, no clock: the caller passes today in. */
public final class PremiumRules {
    private PremiumRules() {}

    public static final int SOON_DAYS = 7;
    public static final int REVIEW_MONTHS = 12;
    public static final int REVIEW_SOON_DAYS = 30;
    /** Insured for less than this share of the replacement cost counts as under-insured. */
    public static final int UNDER_INSURED_BELOW_PCT = 90;

    public record Slot(LocalDate due, BigDecimal amount) {}

    /** Payment dates from the start of cover: monthly and quarterly on the start day (clamped at month end), annual once at the start. Never after the end date. */
    public static List<Slot> schedule(LocalDate start, LocalDate expiry, String frequency, BigDecimal amount) {
        List<Slot> out = new ArrayList<>();
        if (start == null || expiry == null || amount == null || expiry.isBefore(start)) return out;
        int step = "MONTHLY".equals(frequency) ? 1 : "QUARTERLY".equals(frequency) ? 3 : 0;
        if (step == 0) { out.add(new Slot(start, amount)); return out; }
        for (int i = 0; ; i++) {
            LocalDate due = start.plusMonths((long) i * step); // from the original start, so 31 Jan gives 28 Feb then 31 Mar
            if (due.isAfter(expiry)) break;
            out.add(new Slot(due, amount));
        }
        return out;
    }

    /** The slots still to create after a change: those whose date is not already taken by a paid instalment. */
    public static List<Slot> missing(List<Slot> wanted, Set<LocalDate> paidDates) {
        return wanted.stream().filter(s -> !paidDates.contains(s.due())).toList();
    }

    /** PAID, CANCELLED, OVERDUE, DUE_SOON or UPCOMING. Overdue is worked out, never stored. */
    public static String state(String status, LocalDate due, LocalDate today) {
        if ("PAID".equals(status) || "CANCELLED".equals(status)) return status;
        if (due.isBefore(today)) return "OVERDUE";
        return ChronoUnit.DAYS.between(today, due) <= SOON_DAYS ? "DUE_SOON" : "UPCOMING";
    }

    public static String paymentProblem(LocalDate paidOn, BigDecimal paidAmount, LocalDate today) {
        if (paidOn == null) return "Enter the date it was paid";
        if (paidOn.isAfter(today)) return "The payment date cannot be in the future";
        if (paidAmount == null || paidAmount.signum() <= 0) return "Enter the amount paid";
        return null;
    }

    // ── yearly sum-insured review ───────────────────────────────────────────

    /** A review is due 12 months after the last one, or 12 months after cover started if there has never been one. */
    public static LocalDate reviewDue(LocalDate lastReview, LocalDate policyStart) {
        return (lastReview != null ? lastReview : policyStart).plusMonths(REVIEW_MONTHS);
    }

    public static String reviewState(LocalDate due, LocalDate today) {
        if (due.isBefore(today)) return "OVERDUE";
        return ChronoUnit.DAYS.between(today, due) <= REVIEW_SOON_DAYS ? "DUE_SOON" : "OK";
    }

    /** Sum insured as a whole-number percentage of what it would cost to replace; null when there is no figure to compare. */
    public static Integer coverPercent(BigDecimal sumInsured, BigDecimal replacementCost) {
        if (sumInsured == null || replacementCost == null || replacementCost.signum() <= 0) return null;
        return sumInsured.multiply(BigDecimal.valueOf(100)).divide(replacementCost, 0, java.math.RoundingMode.HALF_UP).intValue();
    }

    public static boolean underInsured(BigDecimal sumInsured, BigDecimal replacementCost) {
        Integer pct = coverPercent(sumInsured, replacementCost);
        return pct != null && pct < UNDER_INSURED_BELOW_PCT;
    }

    public static String reviewProblem(LocalDate reviewedOn, BigDecimal replacementCost, BigDecimal newSumInsured, LocalDate today) {
        if (reviewedOn == null) return "Enter the review date";
        if (reviewedOn.isAfter(today)) return "The review date cannot be in the future";
        if (replacementCost == null || replacementCost.signum() <= 0) return "Enter what it would cost to replace";
        if (newSumInsured != null && newSumInsured.signum() <= 0) return "The new sum insured must be more than zero";
        return null;
    }

    /** One CSV cell. Text that starts with = + - @ gets a leading quote so a spreadsheet cannot run it as a formula. */
    public static String csvCell(String s) {
        if (s == null) return "";
        String v = s.replace("\r", " ").replace("\n", " ");
        if (!v.isEmpty() && "=+-@\t".indexOf(v.charAt(0)) >= 0) v = "'" + v;
        return v.contains(",") || v.contains("\"") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
