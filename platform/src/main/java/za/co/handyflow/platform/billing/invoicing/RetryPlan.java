package za.co.handyflow.platform.billing.invoicing;

import java.time.LocalDate;
import java.util.List;

/**
 * When a saved card is charged for an invoice: on the due date, and after a failure 1, 3 and 5 days after the first one (owner decision of 26 December 2026).
 * That is before the company goes to read-only, 7 days after the due date has passed.
 */
public final class RetryPlan {

    static final int[] DAYS = {1, 3, 5};

    private RetryPlan() {}

    /** @param failed the days of the automatic charges that failed, oldest first @return the day of the next one, or null when there is none left */
    public static LocalDate next(LocalDate due, List<LocalDate> failed) {
        if (failed.isEmpty()) return due;
        if (failed.size() > DAYS.length) return null;
        LocalDate planned = failed.get(0).plusDays(DAYS[failed.size() - 1]), last = failed.get(failed.size() - 1);
        return planned.isAfter(last) ? planned : last.plusDays(1);   // after days without a run: never twice on one day
    }
}
