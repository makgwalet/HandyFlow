package za.co.handyflow.platform.bookkeeping.application.internal;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Pure rules for practice invoices (Bookkeeping audit B8). No framework. */
public final class BkBillingRules {

    private BkBillingRules() {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH);

    /** True when the two date ranges share at least one day. */
    public static boolean overlaps(LocalDate aStart, LocalDate aEnd, LocalDate bStart, LocalDate bEnd) {
        return !aStart.isAfter(bEnd) && !bStart.isAfter(aEnd);
    }

    /**
     * A flat monthly fee is charged for the period, so a second invoice for days already invoiced would charge the
     * client twice. Time-and-materials is not covered: its entries are marked billed one by one.
     */
    public static String retainerOverlapMessage(String existingNumber, LocalDate existingStart, LocalDate existingEnd) {
        return "Invoice " + existingNumber + " already covers " + DAY.format(existingStart) + " to " + DAY.format(existingEnd)
                + " for this client. A retainer is billed once for each period; choose dates that do not overlap it.";
    }
}
