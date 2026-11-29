package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Writing off a debt that will not be paid (bad debt). One person asks, a different person approves. The VAT on the written-off
 * part can be claimed back (VAT Act s22(1)) only when the company was an invoice-basis vendor when it issued the invoice, the
 * invoice charged VAT, the debt is written off as irrecoverable and it was not sold at a discount, and the claim is made within
 * the time limit. A later payment on a written-off invoice brings that VAT back (s22(2)). Pure.
 *
 * <p>The claim time limit is a setting, five years until a tax adviser confirms it.</p>
 */
public final class WriteOffRules {
    private WriteOffRules() {}

    public static final String REQUESTED = "REQUESTED", APPROVED = "APPROVED", REJECTED = "REJECTED", REVERSED = "REVERSED";
    public static final int MIN_REASON = 10, MAX_REASON = 500;
    public static final int DEFAULT_RELIEF_YEARS = 5;

    private static BigDecimal money(BigDecimal v) { return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP); }

    /** What an invoice still owes: total less paid, credited and written off; never below zero. */
    public static BigDecimal outstanding(BigDecimal total, BigDecimal paid, BigDecimal credited, BigDecimal writtenOff) {
        return money(money(total).subtract(money(paid)).subtract(money(credited)).subtract(money(writtenOff)).max(BigDecimal.ZERO));
    }

    /** The reason a write-off cannot be asked for, or null. */
    public static String requestProblem(String invoiceStatus, BigDecimal outstanding, BigDecimal amount, String reason, boolean requestPending) {
        if (invoiceStatus == null || "DRAFT".equals(invoiceStatus)) return "Issue the invoice before writing anything off";
        if ("CANCELLED".equals(invoiceStatus)) return "A cancelled invoice has nothing to write off";
        if (requestPending) return "A write-off for this invoice is already waiting for approval";
        if (amount == null || amount.signum() <= 0) return "Enter the amount to write off";
        if (amount.scale() > 2 && amount.stripTrailingZeros().scale() > 2) return "Amounts are in rand and cents";
        if (money(outstanding).signum() <= 0) return "This invoice has nothing outstanding";
        if (money(amount).compareTo(money(outstanding)) > 0) return "The amount is more than the " + money(outstanding).toPlainString() + " still outstanding";
        String r = reason == null ? "" : reason.trim();
        if (r.length() < MIN_REASON) return "Say why the debt is irrecoverable (at least " + MIN_REASON + " characters)";
        if (r.length() > MAX_REASON) return "Keep the reason to " + MAX_REASON + " characters";
        return null;
    }

    /** The reason a request cannot be approved by this person, or null. The person who asked cannot approve. */
    public static String approveProblem(String requestStatus, UUID requestedBy, UUID approver) {
        if (!REQUESTED.equals(requestStatus)) return "This write-off is not waiting for approval";
        if (requestedBy != null && requestedBy.equals(approver)) return "The person who asked for the write-off cannot approve it. Ask someone else";
        return null;
    }

    /** The reason a request cannot be rejected, or null. */
    public static String rejectProblem(String requestStatus, String note) {
        if (!REQUESTED.equals(requestStatus)) return "This write-off is not waiting for approval";
        if (note == null || note.isBlank()) return "Say why it is rejected";
        return null;
    }

    /**
     * The VAT in a written-off amount: the invoice's VAT share after credit notes, so the share of what is left to be paid.
     * {@code remainingTotal} and {@code remainingVat} are the invoice's total and VAT less its credit notes.
     */
    public static BigDecimal vatPart(BigDecimal amount, BigDecimal remainingTotal, BigDecimal remainingVat) {
        if (money(remainingTotal).signum() <= 0 || money(remainingVat).signum() <= 0 || money(amount).signum() <= 0) return money(BigDecimal.ZERO);
        BigDecimal part = money(amount).multiply(money(remainingVat)).divide(money(remainingTotal), 2, RoundingMode.HALF_UP);
        return part.min(money(remainingVat)).min(money(amount));
    }

    /** Whether the VAT can be claimed, and if not why not. */
    public record Relief(boolean claim, String reason) {}

    /**
     * @param registeredOnIssue  whether the company was VAT registered when the invoice was issued
     * @param paymentsBasis      whether the company accounts for VAT on the payments basis (no relief: it never declared the unpaid VAT)
     * @param invoiceChargedVat  whether the invoice charged any VAT
     * @param debtSold           whether the debt was sold or factored at a discount
     * @param reliefYears        the claim time limit in years
     */
    public static Relief relief(boolean registeredOnIssue, boolean paymentsBasis, boolean invoiceChargedVat, boolean debtSold,
                                LocalDate issuedOn, LocalDate writtenOffOn, int reliefYears) {
        if (!registeredOnIssue) return new Relief(false, "The company was not VAT registered when the invoice was issued");
        if (!invoiceChargedVat) return new Relief(false, "The invoice charged no VAT");
        if (paymentsBasis) return new Relief(false, "Payments-basis vendors get no relief: they never declared the VAT on the unpaid amount");
        if (debtSold) return new Relief(false, "A debt sold or factored at a discount does not qualify");
        if (issuedOn != null && writtenOffOn != null && issuedOn.plusYears(Math.max(reliefYears, 0)).isBefore(writtenOffOn))
            return new Relief(false, "The invoice is more than " + reliefYears + " years old, past the time limit for the claim");
        return new Relief(true, null);
    }

    /** The reason an approved write-off cannot be undone, or null. After the VAT period closes it goes through recovery. */
    public static String reverseProblem(String requestStatus, boolean vatPeriodOpen, BigDecimal recovered) {
        if (!APPROVED.equals(requestStatus)) return "Only an approved write-off can be reversed";
        if (money(recovered).signum() > 0) return "Money has already been recovered on this write-off. It cannot be reversed";
        if (!vatPeriodOpen) return "The VAT period of the write-off is closed. Record what is recovered instead";
        return null;
    }

    /** The reason a recovery cannot be recorded, or null. */
    public static String recoveryProblem(BigDecimal amount, BigDecimal writtenOff, BigDecimal recoveredSoFar) {
        if (amount == null || amount.signum() <= 0) return "Enter the amount recovered";
        if (money(writtenOff).signum() <= 0) return "Nothing was written off on this invoice";
        BigDecimal room = money(writtenOff).subtract(money(recoveredSoFar));
        if (money(amount).compareTo(room) > 0) return "More than the " + room.toPlainString() + " still written off";
        return null;
    }

    /** What a recovery brings back: the amount, and the VAT in it (re-declared), the last recovery taking any remaining cents. */
    public record Recovery(BigDecimal amount, BigDecimal vat, BigDecimal income) {}

    public static Recovery recovery(BigDecimal recovered, BigDecimal writtenOff, BigDecimal reliefVat, BigDecimal recoveredSoFar, BigDecimal vatRecoveredSoFar) {
        BigDecimal amount = money(recovered);
        BigDecimal vat;
        if (money(reliefVat).signum() <= 0 || money(writtenOff).signum() <= 0) vat = money(BigDecimal.ZERO);
        else if (amount.add(money(recoveredSoFar)).compareTo(money(writtenOff)) >= 0) vat = money(reliefVat).subtract(money(vatRecoveredSoFar));
        else vat = amount.multiply(money(reliefVat)).divide(money(writtenOff), 2, RoundingMode.HALF_UP).min(money(reliefVat).subtract(money(vatRecoveredSoFar)));
        vat = vat.max(money(BigDecimal.ZERO));
        return new Recovery(amount, vat, amount.subtract(vat));
    }

    /** The invoice status once something is written off: WRITTEN_OFF when nothing is left to pay, else it keeps its status. */
    public static String statusAfter(String currentStatus, BigDecimal outstandingAfter, BigDecimal writtenOffTotal) {
        if (money(writtenOffTotal).signum() > 0 && money(outstandingAfter).signum() == 0) return "WRITTEN_OFF";
        return currentStatus;
    }
}
