package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;

/** The words staff read when a recurring schedule's yearly price increase has been applied. */
public final class RecurringEscalationNotice {
    private RecurringEscalationNotice() {}

    public static String title(String scheduleTitle) { return "Yearly price increase applied: " + scheduleTitle; }

    public static String message(String title, BigDecimal percent, BigDecimal totalBefore, BigDecimal totalAfter, java.time.LocalDate appliedOn, java.time.LocalDate nextOn) {
        return "The recurring schedule \"" + title + "\" went up by " + plain(percent) + "% on " + appliedOn + ". Each invoice is now R "
                + String.format(java.util.Locale.US, "%,.2f", totalAfter) + " including VAT, up from R " + String.format(java.util.Locale.US, "%,.2f", totalBefore)
                + ". The next increase is on " + nextOn + ". Invoices already made are not changed.";
    }

    private static String plain(BigDecimal p) { return p.stripTrailingZeros().toPlainString(); }
}
