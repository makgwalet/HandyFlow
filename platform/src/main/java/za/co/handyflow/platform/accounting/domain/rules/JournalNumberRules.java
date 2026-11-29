package za.co.handyflow.platform.accounting.domain.rules;

import java.time.LocalDate;

/**
 * Journal numbers: {@code JE-YYYY-NNNNN}, numbered per company and per year, by the year of the journal's own date
 * (audit section 2: the year used to be the year the journal was keyed in, so a December journal keyed in January
 * carried next year's number). Pure.
 */
public final class JournalNumberRules {

    private JournalNumberRules() {}

    /** The year a journal's number belongs to: the year of its entry date. */
    public static int yearOf(LocalDate entryDate) {
        if (entryDate == null) throw new IllegalArgumentException("A journal needs a date to be numbered");
        return entryDate.getYear();
    }

    public static String format(int year, int sequence) {
        if (sequence < 1) throw new IllegalArgumentException("Journal numbers start at 1");
        return String.format("JE-%d-%05d", year, sequence);
    }
}
