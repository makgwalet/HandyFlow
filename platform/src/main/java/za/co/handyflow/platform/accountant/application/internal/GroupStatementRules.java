package za.co.handyflow.platform.accountant.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Ageing for a group statement. Pure, so it is tested without Spring. */
public final class GroupStatementRules {
    private GroupStatementRules() {}

    public static final String CURRENT = "CURRENT", D1_30 = "D1_30", D31_60 = "D31_60", D61_90 = "D61_90", OVER_90 = "OVER_90";

    /** Whole days past the due date, never negative. */
    public static int daysOverdue(LocalDate due, LocalDate today) {
        return (int) Math.max(0, ChronoUnit.DAYS.between(due, today));
    }

    public static String bucket(int daysOverdue) {
        if (daysOverdue <= 0) return CURRENT;
        if (daysOverdue <= 30) return D1_30;
        if (daysOverdue <= 60) return D31_60;
        if (daysOverdue <= 90) return D61_90;
        return OVER_90;
    }

    /** Total less payments and credits, floored at zero. */
    public static BigDecimal balance(BigDecimal total, BigDecimal paid, BigDecimal credited) {
        return balance(total.subtract(credited == null ? BigDecimal.ZERO : credited), paid);
    }

    /** Total less payments, floored at zero so an overpayment never shows as negative debt on a statement. */
    public static BigDecimal balance(BigDecimal total, BigDecimal paid) {
        BigDecimal b = total.subtract(paid == null ? BigDecimal.ZERO : paid);
        return b.signum() < 0 ? BigDecimal.ZERO : b;
    }
}
