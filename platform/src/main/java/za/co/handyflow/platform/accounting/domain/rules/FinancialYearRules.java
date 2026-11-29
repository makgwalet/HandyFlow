package za.co.handyflow.platform.accounting.domain.rules;

import java.time.LocalDate;

/** The company's financial year (audit finding 1.5): it starts on the first day of a chosen month. Pure. */
public final class FinancialYearRules {

    public static final int DEFAULT_START_MONTH = 1;

    private FinancialYearRules() {}

    /** Null when the month is usable, otherwise what is wrong. */
    public static String monthProblem(Integer month) {
        if (month == null || month < 1 || month > 12) return "Choose the month the financial year starts in, from 1 (January) to 12 (December)";
        return null;
    }

    /** The first day of the financial year that {@code date} falls in. */
    public static LocalDate startOf(LocalDate date, int startMonth) {
        String problem = monthProblem(startMonth);
        if (problem != null) throw new IllegalArgumentException(problem);
        int year = date.getMonthValue() >= startMonth ? date.getYear() : date.getYear() - 1;
        return LocalDate.of(year, startMonth, 1);
    }

    /** The last day of the financial year that starts on {@code start}. */
    public static LocalDate endOf(LocalDate start) {
        return start.plusYears(1).minusDays(1);
    }
}
