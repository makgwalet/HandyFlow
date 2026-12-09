package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;

/** Pure rules for voiding an invoice raised by mistake. The first problem found, in plain words, or null when it may go ahead. */
public final class BkInvoiceVoidRules {
    private BkInvoiceVoidRules() {}

    public static final int MIN_REASON = 10;
    public static final String VOID = "VOID";

    public static String problem(String status, BigDecimal amountPaid, String reason) {
        if (VOID.equals(status)) return "This invoice has already been voided.";
        boolean paid = amountPaid != null && amountPaid.signum() > 0;
        if (paid || "PAID".equals(status) || "PARTIAL".equals(status))
            return "Payments have been recorded against this invoice. There is no refund step here yet, so it cannot be voided.";
        if (reason == null || reason.trim().length() < MIN_REASON) return "Say why the invoice is being voided (at least " + MIN_REASON + " characters).";
        return null;
    }
}
