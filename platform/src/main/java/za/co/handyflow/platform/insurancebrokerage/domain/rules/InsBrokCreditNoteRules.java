package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Credit notes against commission invoices. A credit note lowers what is still owed on one sent invoice, by an amount that includes VAT, never more
 * than is still owed. The VAT part follows the invoice's own recorded VAT: no rate is held here. Pure.
 */
public final class InsBrokCreditNoteRules {

    private InsBrokCreditNoteRules() {}

    /** What is wrong with a credit, or null. {@code balance} is what is still owed after payments and earlier credits. */
    public static String problem(String invoiceStatus, BigDecimal balance, BigDecimal amount, String reason) {
        if ("DRAFT".equals(invoiceStatus)) return "Only an invoice that has been sent can be credited.";
        if (amount == null || amount.signum() <= 0) return "The credit must be more than zero.";
        if (amount.scale() > 2) return "Enter the credit in rands and cents.";
        if (balance == null || balance.signum() <= 0) return "This invoice has nothing left owing, so there is nothing to credit.";
        if (amount.compareTo(balance) > 0) return "The credit is more than the balance still owing.";
        return reasonProblem(reason);
    }

    public static String reasonProblem(String reason) {
        if (reason == null || reason.trim().length() < 5) return "Give a reason, so it can be explained later.";
        if (reason.trim().length() > 300) return "The reason is too long.";
        if (InsBrokRules.looksLikeIdNumber(reason)) return "Do not put identity numbers in a note";
        return null;
    }

    /**
     * The VAT part of a credit that includes VAT: the invoice's VAT share of the amount, to the cent, never more than the invoice VAT still uncredited.
     * A credit that takes everything still creditable takes all the VAT still uncredited, so the credits together never leave a cent over or short.
     */
    public static BigDecimal vatPart(BigDecimal amount, BigDecimal invoiceTotal, BigDecimal invoiceVat, BigDecimal creditedSoFar, BigDecimal vatCreditedSoFar) {
        BigDecimal vatLeft = invoiceVat.subtract(vatCreditedSoFar);
        if (vatLeft.signum() <= 0 || invoiceTotal.signum() <= 0) return BigDecimal.ZERO.setScale(2);
        if (amount.add(creditedSoFar).compareTo(invoiceTotal) >= 0) return vatLeft;
        BigDecimal share = amount.multiply(invoiceVat).divide(invoiceTotal, 2, RoundingMode.HALF_UP);
        return share.min(vatLeft);
    }

    public static String number(long n) { return "IB-CN-%05d".formatted(n); }
}
