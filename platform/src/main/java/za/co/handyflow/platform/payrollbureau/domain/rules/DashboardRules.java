package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Small calculations behind the bureau dashboard, kept pure so they can be tested. */
public final class DashboardRules {
    private DashboardRules() {}

    public static final String ON_TRACK = "ON_TRACK";
    public static final String ATTENTION = "ATTENTION";

    /** Runs being worked on, as opposed to finished (FINALISED) or undone (REVERSED). */
    public static final Set<String> OPEN_STATUSES = Set.of("DRAFT", "CALCULATED", "APPROVED", "AWAITING_CLIENT", "CLIENT_APPROVED");

    public static boolean isOpen(String runStatus) { return runStatus != null && OPEN_STATUSES.contains(runStatus); }

    /** The {@code count} months ending with {@code last}, oldest first. */
    public static List<YearMonth> monthsEndingAt(YearMonth last, int count) {
        List<YearMonth> out = new ArrayList<>();
        for (int i = count - 1; i >= 0; i--) out.add(last.minusMonths(i));
        return out;
    }

    /** Percentage change from previous to current, one decimal; null when there is nothing to compare with. */
    public static BigDecimal changePercent(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.signum() == 0) return null;
        return current.subtract(previous).multiply(new BigDecimal("100")).divide(previous, 1, RoundingMode.HALF_UP);
    }

    /** Share of due deadlines that were filed on or before their due date, one decimal; null when none were due. */
    public static BigDecimal complianceRate(int filedOnTime, int due) {
        if (due <= 0) return null;
        return BigDecimal.valueOf(filedOnTime).multiply(new BigDecimal("100")).divide(BigDecimal.valueOf(due), 1, RoundingMode.HALF_UP);
    }

    /** A client needs attention when a deadline is overdue or a run whose pay date has passed is still open. */
    public static String health(int overdueDeadlines, int openRunsPastPayDate) {
        return overdueDeadlines > 0 || openRunsPastPayDate > 0 ? ATTENTION : ON_TRACK;
    }
}
