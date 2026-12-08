package za.co.handyflow.platform.accountant.application.internal;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/** Pure rules for what may be done to a fee note, and what it is still owed. */
public final class FeeNoteRules {

    public static final Set<String> OPEN = Set.of("SENT", "PARTIAL", "OVERDUE");

    private FeeNoteRules() {}

    public static BigDecimal balance(BigDecimal total, BigDecimal paid, BigDecimal credited) {
        BigDecimal b = total.subtract(nz(paid)).subtract(nz(credited));
        return b.signum() < 0 ? BigDecimal.ZERO : b;
    }

    /** DRAFT is issued once. After that the email may be re-sent while the note is still owed. */
    public static boolean statusChangesOnSend(String status) { return "DRAFT".equals(status); }

    public static void checkCanSend(String status) {
        if ("DRAFT".equals(status) || OPEN.contains(status)) return;
        throw bad("A fee note that is " + label(status) + " cannot be sent.", "FEE_NOTE_NOT_SENDABLE");
    }

    public static void checkCanPay(String status, BigDecimal balance, BigDecimal amount,
                                   LocalDate paymentDate, LocalDate invoiceDate, LocalDate today) {
        if ("DRAFT".equals(status))
            throw bad("Send the fee note to the client first. A payment cannot be recorded on a draft.", "FEE_NOTE_IS_DRAFT");
        if (!OPEN.contains(status))
            throw bad("A fee note that is " + label(status) + " cannot take a payment.", "FEE_NOTE_CLOSED");
        if (amount == null || amount.signum() <= 0)
            throw bad("The payment amount must be more than zero.", "PAYMENT_AMOUNT_INVALID");
        if (amount.compareTo(balance) > 0)
            throw bad("The payment is R" + amount.toPlainString() + " but only R" + balance.toPlainString()
                    + " is still owed.", "PAYMENT_EXCEEDS_BALANCE");
        if (paymentDate.isAfter(today))
            throw bad("The payment date cannot be in the future.", "PAYMENT_DATE_FUTURE");
        if (paymentDate.isBefore(invoiceDate))
            throw bad("The payment date is before the fee note date (" + invoiceDate + ").", "PAYMENT_BEFORE_INVOICE");
    }

    /** Only a draft can be cancelled. An issued fee note is corrected with a credit note. */
    public static void checkCanCancel(String status) {
        if (!"DRAFT".equals(status))
            throw bad("Only a draft fee note can be cancelled. Credit a fee note that was already sent.", "FEE_NOTE_NOT_DRAFT");
    }

    public static void checkCanWriteOff(String status, BigDecimal balance, String reason) {
        if (!OPEN.contains(status))
            throw bad("Only a sent fee note with an amount still owed can be written off.", "FEE_NOTE_NOT_WRITABLE");
        if (balance.signum() <= 0)
            throw bad("Nothing is owed on this fee note.", "NOTHING_OWED");
        if (reason == null || reason.trim().length() < 5)
            throw bad("Give a reason for the write-off (at least 5 characters).", "WRITE_OFF_REASON_REQUIRED");
    }

    /** Status after a payment brought the paid total to {@code paid}. */
    public static String statusAfterPayment(String current, BigDecimal total, BigDecimal paid, BigDecimal credited) {
        BigDecimal bal = balance(total, paid, credited);
        if (bal.signum() == 0) return "PAID";
        return nz(paid).signum() > 0 || nz(credited).signum() > 0 ? "PARTIAL" : current;
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static String label(String s) { return s.toLowerCase().replace('_', ' '); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.CONFLICT, code); }
}
