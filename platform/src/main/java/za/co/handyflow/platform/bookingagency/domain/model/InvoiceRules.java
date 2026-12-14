package za.co.handyflow.platform.bookingagency.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * The money rules of a booking agency invoice, with no database and no framework so each one can be tested on its own.
 * A method that checks something returns a problem code, or null when all is well; {@link #message} gives the words.
 */
public final class InvoiceRules {

    public static final String DRAFT = "DRAFT", SENT = "SENT", PARTIAL = "PARTIAL", PAID = "PAID", OVERDUE = "OVERDUE", VOID = "VOID";

    private InvoiceRules() {}

    /** Why a payment cannot be recorded now, or null when it can. */
    public static String paymentProblem(String status, BigDecimal total, BigDecimal alreadyPaid, BigDecimal amount,
                                        LocalDate paidDate, LocalDate today) {
        if (VOID.equals(status)) return "INVOICE_VOID";
        if (DRAFT.equals(status)) return "INVOICE_NOT_SENT";
        if (CreditRules.CREDITED.equals(status)) return "INVOICE_CREDITED";
        if (PAID.equals(status)) return "ALREADY_PAID";
        if (amount == null || amount.signum() <= 0) return "AMOUNT_INVALID";
        if (amount.scale() > 2) return "AMOUNT_INVALID";
        if (amount.compareTo(total.subtract(alreadyPaid)) > 0) return "OVER_PAYMENT";
        if (paidDate == null) return "PAID_DATE_REQUIRED";
        if (paidDate.isAfter(today)) return "PAID_DATE_IN_FUTURE";
        return null;
    }

    /** Why an invoice cannot be voided, or null when it can. Only an invoice with no money received can be voided. */
    public static String voidProblem(String status, BigDecimal amountPaid) {
        if (VOID.equals(status)) return "ALREADY_VOID";
        if (PAID.equals(status) || (amountPaid != null && amountPaid.signum() > 0)) return "HAS_PAYMENTS";
        return null;
    }

    /** As {@link #voidProblem(String, BigDecimal)}, and an invoice that has been credited cannot be voided either: credit the rest instead. */
    public static String voidProblem(String status, BigDecimal amountPaid, BigDecimal credited) {
        String p = voidProblem(status, amountPaid);
        if (p != null) return p;
        return credited != null && credited.signum() > 0 ? "HAS_CREDITS" : null;
    }

    public static String message(String code, BigDecimal balance) {
        return switch (code) {
            case "INVOICE_CREDITED" -> "This invoice has been credited in full, so no payment can be recorded on it.";
            case "HAS_CREDITS" -> "An invoice with credit notes cannot be voided. Credit the rest of it instead.";
            case "INVOICE_VOID" -> "This invoice has been voided, so no payment can be recorded on it.";
            case "INVOICE_NOT_SENT" -> "Send the invoice first. A payment can only be recorded on an invoice that has been sent.";
            case "ALREADY_PAID" -> "This invoice is already paid in full.";
            case "AMOUNT_INVALID" -> "Enter an amount greater than zero, with at most two decimals.";
            case "OVER_PAYMENT" -> "That is more than the balance of R " + (balance == null ? "" : balance.toPlainString()) + ".";
            case "PAID_DATE_REQUIRED" -> "Enter the date the money was received.";
            case "PAID_DATE_IN_FUTURE" -> "The payment date cannot be in the future.";
            case "ALREADY_VOID" -> "This invoice is already voided.";
            case "HAS_PAYMENTS" -> "An invoice that has received money cannot be voided.";
            default -> "That cannot be done on this invoice.";
        };
    }

    /** The status once a payment has been added: paid in full, otherwise overdue if the due date has gone, else part paid. */
    public static String statusAfterPayment(BigDecimal total, BigDecimal paidAfter, LocalDate dueDate, LocalDate today) {
        if (paidAfter.compareTo(total) >= 0) return PAID;
        return dueDate.isBefore(today) ? OVERDUE : PARTIAL;
    }

    /** Whole days past the due date; zero or less when not yet due. */
    public static long daysOverdue(LocalDate dueDate, LocalDate today) {
        return ChronoUnit.DAYS.between(dueDate, today);
    }

    /** Ageing bucket for the statement: CURRENT (not yet due), then 1-30, 31-60, 61-90 and over 90 days past due. */
    public static String bucket(LocalDate dueDate, LocalDate today) {
        long d = daysOverdue(dueDate, today);
        if (d <= 0) return "CURRENT";
        if (d <= 30) return "D1_30";
        if (d <= 60) return "D31_60";
        if (d <= 90) return "D61_90";
        return "D90_PLUS";
    }
}
