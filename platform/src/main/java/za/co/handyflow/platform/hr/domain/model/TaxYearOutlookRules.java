package za.co.handyflow.platform.hr.domain.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Whether payroll is about to run out of approved tax tables. Pure. */
public final class TaxYearOutlookRules {
    private TaxYearOutlookRules() {}

    /** The warning starts on 1 February, a month before the year starts. */
    public static LocalDate warnFrom(int nextTaxYear) { return LocalDate.of(nextTaxYear - 1, 2, 1); }

    /** True when the current year has no approved rules, or from 1 February when next year has none. */
    public static boolean warn(LocalDate today, boolean currentReady, boolean nextReady) {
        int next = TaxYearRules.taxYearOf(today) + 1;
        return !currentReady || (!nextReady && !today.isBefore(warnFrom(next)));
    }

    public static long daysUntilNextStarts(LocalDate today) {
        return ChronoUnit.DAYS.between(today, TaxYearRules.startOf(TaxYearRules.taxYearOf(today) + 1));
    }
}
