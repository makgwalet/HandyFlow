package za.co.handyflow.platform.accountant.application.internal;

import za.co.handyflow.platform.accountant.dto.PracticeServiceDtos.WorkloadRow;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * The thresholds behind the practice attention screen. They are management defaults, not SARS rules,
 * so they live here in one place where the practice can change them in code review.
 */
public final class PracticeAttentionRules {
    private PracticeAttentionRules() {}

    /** Deadlines due within this many days (or already overdue) are shown. */
    public static final int DEADLINE_WINDOW_DAYS = 14;
    /** A person is flagged when any one of these is reached. */
    public static final int OVERLOAD_OVERDUE_DEADLINES = 3;
    public static final int OVERLOAD_NEXT_30_DAYS = 25;
    public static final BigDecimal OVERLOAD_HOURS_30_DAYS = new BigDecimal("190");
    /** Low realisation: billed below this percent of standard value, once the standard value is worth looking at. */
    public static final BigDecimal LOW_REALISATION_PERCENT = new BigDecimal("70");
    public static final BigDecimal LOW_REALISATION_MIN_VALUE = new BigDecimal("1000");

    /** Why a person looks overloaded; empty when they do not. */
    public static List<String> overloadReasons(WorkloadRow r) {
        List<String> out = new ArrayList<>();
        if (r.deadlinesOverdue() >= OVERLOAD_OVERDUE_DEADLINES)
            out.add(r.deadlinesOverdue() + " overdue deadlines");
        int next = r.deadlinesNext30Days() + r.serviceRunsDue();
        if (next >= OVERLOAD_NEXT_30_DAYS)
            out.add(next + " deadlines and service runs in the next 30 days");
        if (r.hoursLast30Days() != null && r.hoursLast30Days().compareTo(OVERLOAD_HOURS_30_DAYS) >= 0)
            out.add(r.hoursLast30Days().stripTrailingZeros().toPlainString() + " hours logged in 30 days");
        return out;
    }

    /**
     * How worried to be about a deadline. Overdue is always critical; a deadline in the window is
     * high when the client still owes documents or has no completed FICA, otherwise a watch item.
     * Returns null when it is outside the window.
     */
    public static String deadlineRisk(long daysToDue, boolean documentsOverdue, boolean ficaIncomplete) {
        if (daysToDue < 0) return "CRITICAL";
        if (daysToDue > DEADLINE_WINDOW_DAYS) return null;
        return (documentsOverdue || ficaIncomplete) ? "HIGH" : "WATCH";
    }

    /** Share of completed requests that came back after their due date; null when there is nothing to measure. */
    public static BigDecimal lateRatePercent(int lateCompleted, int totalCompleted) {
        if (totalCompleted <= 0) return null;
        return BigDecimal.valueOf(lateCompleted * 100L).divide(BigDecimal.valueOf(totalCompleted), 0, RoundingMode.HALF_UP);
    }

    public static boolean lowRealisation(BigDecimal realisationPercent, BigDecimal standardValue) {
        return realisationPercent != null && standardValue != null
                && standardValue.compareTo(LOW_REALISATION_MIN_VALUE) >= 0
                && realisationPercent.compareTo(LOW_REALISATION_PERCENT) < 0;
    }
}
