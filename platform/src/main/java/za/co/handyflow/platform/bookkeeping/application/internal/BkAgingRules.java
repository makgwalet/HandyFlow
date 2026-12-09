package za.co.handyflow.platform.bookkeeping.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;

/** Pure rules for the aged debtors report: which invoices count as owed, and how late each is. No framework. */
public final class BkAgingRules {

    private BkAgingRules() {}

    public static final String CURRENT = "CURRENT", D1_30 = "D1_30", D31_60 = "D31_60", D61_90 = "D61_90", D90_PLUS = "D90_PLUS";
    private static final Set<String> NOT_OWED = Set.of("DRAFT", "PAID", "VOID", "CANCELLED");

    /** An invoice is owed once it has gone out, is not cancelled, and has something left to pay. */
    public static boolean isOwed(String status, java.math.BigDecimal total, java.math.BigDecimal paid) {
        return !NOT_OWED.contains(status) && total.subtract(paid).signum() > 0;
    }

    /** Whole days past the due date; zero or negative means not yet late. */
    public static long daysLate(LocalDate due, LocalDate today) { return ChronoUnit.DAYS.between(due, today); }

    public static String bucket(LocalDate due, LocalDate today) {
        long d = daysLate(due, today);
        if (d <= 0) return CURRENT;
        if (d <= 30) return D1_30;
        if (d <= 60) return D31_60;
        if (d <= 90) return D61_90;
        return D90_PLUS;
    }
}
