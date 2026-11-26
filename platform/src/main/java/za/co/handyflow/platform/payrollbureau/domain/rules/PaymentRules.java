package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Where a run's bank file stands once it leaves the bureau: MADE, then SENT to the bank, then PAID.
 * Sending and confirming must be done by someone other than whoever made the file, unless an administrator does it.
 */
public final class PaymentRules {
    private PaymentRules() {}

    public static final String NO_FILE = "NO_FILE";
    public static final String MADE = "MADE";
    public static final String SENT = "SENT";
    public static final String PAID = "PAID";
    public static final String RETURNED = "RETURNED";
    public static final String REPAID = "REPAID";
    public static final int MIN_REFERENCE = 3;
    public static final int MAX_REFERENCE = 60;

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String separation(UUID madeBy, UUID actor, boolean admin) {
        if (!admin && madeBy != null && madeBy.equals(actor)) {
            return "Someone other than the person who made the bank file must do this. An administrator can do it too.";
        }
        return null;
    }

    /** Why the file cannot be marked as sent to the bank, or null. */
    public static String sendProblem(boolean fileActive, String paymentStatus, UUID madeBy, UUID actor, boolean admin) {
        if (!fileActive) return "This bank file has been replaced. Use the current one.";
        if (!MADE.equals(paymentStatus)) return "This file is already marked " + paymentStatus.toLowerCase() + ".";
        return separation(madeBy, actor, admin);
    }

    /** Why the file cannot be marked paid, or null. {@code madeOn} is the day the file was made. */
    public static String paidProblem(boolean fileActive, String paymentStatus, UUID madeBy, UUID actor, boolean admin,
                                     String reference, LocalDate paidOn, LocalDate madeOn, LocalDate today) {
        if (!fileActive) return "This bank file has been replaced. Use the current one.";
        if (!SENT.equals(paymentStatus)) return MADE.equals(paymentStatus) ? "Mark the file as sent to the bank first." : "This file is already marked paid.";
        String sep = separation(madeBy, actor, admin);
        if (sep != null) return sep;
        String ref = referenceProblem(reference);
        if (ref != null) return ref;
        if (paidOn == null) return "Say which day the bank paid.";
        if (paidOn.isAfter(today)) return "The payment day cannot be in the future.";
        if (madeOn != null && paidOn.isBefore(madeOn)) return "The payment day cannot be before the file was made.";
        return null;
    }

    public static String referenceProblem(String reference) {
        if (blank(reference) || reference.trim().length() < MIN_REFERENCE) return "Enter the bank's reference for this payment.";
        if (reference.trim().length() > MAX_REFERENCE) return "The reference is at most " + MAX_REFERENCE + " characters.";
        return null;
    }

    /** Taking a send back is only possible before the bank has paid, and needs a reason. */
    public static String unsendProblem(String paymentStatus, String reason) {
        if (!SENT.equals(paymentStatus)) return "Only a file marked sent can be taken back.";
        if (blank(reason) || reason.trim().length() < 5) return "Say why the file is being taken back.";
        if (reason.trim().length() > 500) return "The reason is at most 500 characters.";
        return null;
    }

    /** A new bank file is refused once the current one is with the bank, since both could be paid. */
    public static String replaceProblem(String activePaymentStatus) {
        if (SENT.equals(activePaymentStatus) || PAID.equals(activePaymentStatus)) {
            return "The current bank file is marked " + activePaymentStatus.toLowerCase()
                    + ". A second file could pay people twice. If it was not sent after all, take the send back first.";
        }
        return null;
    }

    /** Why a payment cannot be recorded as returned, or null. */
    public static String returnProblem(String paymentStatus, String reason, BigDecimal amount, boolean openReturnExists, boolean inFile) {
        if (!SENT.equals(paymentStatus) && !PAID.equals(paymentStatus)) return "Only a file that has gone to the bank can have returned payments.";
        if (!inFile) return "This employee was not paid by the bank file.";
        if (amount == null || amount.signum() <= 0) return "This employee has no payment to return.";
        if (openReturnExists) return "This employee's payment is already recorded as returned.";
        if (blank(reason) || reason.trim().length() < 5) return "Say why the bank returned it (for example, account closed).";
        if (reason.trim().length() > 500) return "The reason is at most 500 characters.";
        return null;
    }

    /** Why a returned payment cannot be marked paid again, or null. */
    public static String repayProblem(String returnStatus, String reference, LocalDate repaidOn, LocalDate returnedOn, LocalDate today) {
        if (!RETURNED.equals(returnStatus)) return "This payment is already marked paid again.";
        String ref = referenceProblem(reference);
        if (ref != null) return ref;
        if (repaidOn == null) return "Say which day it was paid again.";
        if (repaidOn.isAfter(today)) return "The day cannot be in the future.";
        if (returnedOn != null && repaidOn.isBefore(returnedOn)) return "It cannot be paid again before it was returned.";
        return null;
    }

    /** The state shown for a run: no active file, or the file's payment status. */
    public static String state(boolean hasActiveFile, String paymentStatus) { return hasActiveFile ? paymentStatus : NO_FILE; }

    /** Pay day passed and the money is not confirmed paid. */
    public static boolean overdue(LocalDate payDate, String state, LocalDate today) {
        return payDate != null && payDate.isBefore(today) && !PAID.equals(state);
    }

    /** Whether an older run still belongs on the list: recent, or not yet confirmed paid. */
    public static boolean listed(LocalDate payDate, String state, int openReturns, LocalDate today, int recentDays) {
        return !PAID.equals(state) || openReturns > 0 || (payDate != null && !payDate.isBefore(today.minusDays(recentDays)));
    }
}
