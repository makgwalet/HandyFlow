package za.co.handyflow.platform.bookingagency.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * The rules for credit notes, with no database. A credit note can be for any part of the invoice that has not been credited yet, even
 * when the client has already paid it: the part that was paid becomes credit on the client's account (see {@link CreditMoveRules}); no money
 * is paid back. An invoice that has not been sent or is void cannot be credited. Amounts are what the customer sees, VAT included.
 */
public final class CreditRules {

    private CreditRules() {}

    public static final String CREDITED = "CREDITED";

    public record Split(BigDecimal subtotal, BigDecimal vat) {}

    /** Why a credit cannot be made, or null. {@code creditable} is the invoice total less credit notes already made (what has been paid does not matter). */
    public static String problem(String status, BigDecimal creditable, BigDecimal amount, String reason) {
        if (InvoiceRules.VOID.equals(status)) return "INVOICE_VOID";
        if (InvoiceRules.DRAFT.equals(status)) return "INVOICE_NOT_SENT";
        if (CREDITED.equals(status) || creditable == null || creditable.signum() <= 0) return "NOTHING_OWED";
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2) return "AMOUNT_INVALID";
        if (amount.compareTo(creditable) > 0) return "OVER_CREDIT";
        if (reason == null || reason.trim().length() < 3) return "REASON_REQUIRED";
        if (reason.trim().length() > 500) return "REASON_TOO_LONG";
        return null;
    }

    public static String message(String code, BigDecimal creditable) {
        return switch (code) {
            case "INVOICE_VOID" -> "This invoice has been voided, so it cannot be credited.";
            case "INVOICE_NOT_SENT" -> "This invoice has not been sent. Void it instead of crediting it.";
            case "NOTHING_OWED" -> "This invoice has already been credited in full.";
            case "AMOUNT_INVALID" -> "Enter an amount greater than zero, with at most two decimals.";
            case "OVER_CREDIT" -> "A credit cannot be more than what has not been credited yet, R " + (creditable == null ? "" : creditable.toPlainString()) + ".";
            case "REASON_REQUIRED" -> "Say why you are crediting this invoice.";
            case "REASON_TOO_LONG" -> "The reason can be at most 500 characters.";
            default -> "That credit cannot be made.";
        };
    }

    /**
     * Splits a credit (VAT included) into amount and VAT in the same proportion as the invoice. The credit that finishes crediting the whole
     * invoice takes what is left of the invoice's VAT, so all the credit notes together add up to the invoice to the cent.
     */
    public static Split split(BigDecimal invoiceTotal, BigDecimal invoiceVat, BigDecimal creditedBefore, BigDecimal creditedVatBefore, BigDecimal amount) {
        BigDecimal vat;
        if (invoiceVat == null || invoiceVat.signum() == 0 || invoiceTotal.signum() == 0) {
            vat = BigDecimal.ZERO;
        } else if (creditedBefore.add(amount).compareTo(invoiceTotal) >= 0) {
            vat = invoiceVat.subtract(creditedVatBefore);
        } else {
            vat = amount.multiply(invoiceVat).divide(invoiceTotal, 2, RoundingMode.HALF_UP);
        }
        vat = vat.max(BigDecimal.ZERO).min(amount);
        return new Split(amount.subtract(vat), vat);
    }

    /**
     * The invoice's status after a credit. Nothing owed and nothing paid: CREDITED. Nothing owed after payments and credit: PAID.
     * Still owing: overdue if the due date has gone, else part paid (or as it was, when nothing has been paid or credited before).
     */
    public static String statusAfterCredit(String before, BigDecimal total, BigDecimal paid, BigDecimal creditedAfter, LocalDate dueDate, LocalDate today) {
        BigDecimal owed = total.subtract(paid).subtract(creditedAfter);
        if (owed.signum() <= 0) return paid.signum() > 0 ? InvoiceRules.PAID : CREDITED;
        if (dueDate.isBefore(today)) return InvoiceRules.OVERDUE;
        return paid.signum() > 0 ? InvoiceRules.PARTIAL : before;
    }
}
