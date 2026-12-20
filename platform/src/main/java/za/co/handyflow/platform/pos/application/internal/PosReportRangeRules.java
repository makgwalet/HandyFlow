package za.co.handyflow.platform.pos.application.internal;

import java.time.LocalDate;

/** POS-9: the date range every report and export accepts. Pure. */
final class PosReportRangeRules {
    private PosReportRangeRules() {}

    static final int MAX_DAYS = 366;

    /** Null when the range is fine, else what is wrong. Both days are included. */
    static String problem(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "Choose a start and an end date";
        if (to.isBefore(from)) return "The end date is before the start date";
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) return "Choose at most " + MAX_DAYS + " days";
        return null;
    }
}
