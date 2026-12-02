package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** The small calculations behind the dashboard and reports, kept apart from the database so they can be tested. */
public final class RecAgencyReportMath {

    public static final int SOON_DAYS = 14;
    public static final int EXPIRY_WARNING_DAYS = 30;
    public static final int QUIET_ROLE_DAYS = 14;

    private RecAgencyReportMath() {}

    /** The ageing bucket for money still owed: how late is it on the given day. */
    public static String ageingBucket(LocalDate dueDate, LocalDate today) {
        if (dueDate == null || !today.isAfter(dueDate)) return "Not yet due";
        long late = ChronoUnit.DAYS.between(dueDate, today);
        if (late <= 30) return "1-30 days late";
        if (late <= 60) return "31-60 days late";
        if (late <= 90) return "61-90 days late";
        return "Over 90 days late";
    }

    public static final String[] AGEING_BUCKETS = {"Not yet due", "1-30 days late", "31-60 days late", "61-90 days late", "Over 90 days late"};

    /** Whole days from a to b, never negative. */
    public static long daysBetween(LocalDate a, LocalDate b) {
        if (a == null || b == null) return 0;
        return Math.max(0, ChronoUnit.DAYS.between(a, b));
    }

    /** True when the date falls from today up to and including `days` days ahead. */
    public static boolean within(LocalDate date, LocalDate today, int days) {
        return date != null && !date.isBefore(today) && !date.isAfter(today.plusDays(days));
    }

    /** A percentage of part in whole, one decimal place; 0 when there is no whole. */
    public static double percent(long part, long whole) {
        if (whole <= 0) return 0;
        return Math.round(part * 1000.0 / whole) / 10.0;
    }

    /** An invoice is overdue when it has been sent, still owes money, and is past its due date. */
    public static boolean isOverdue(String status, java.math.BigDecimal balance, LocalDate dueDate, LocalDate today) {
        if (status == null || "DRAFT".equals(status) || "PAID".equals(status) || "CREDITED".equals(status)) return false;
        return balance != null && balance.signum() > 0 && dueDate != null && today.isAfter(dueDate);
    }
}
