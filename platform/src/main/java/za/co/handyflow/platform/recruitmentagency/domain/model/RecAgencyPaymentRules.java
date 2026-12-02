package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.util.Set;

/**
 * When a payment may be recorded against an invoice. Pure rules.
 * <p>
 * Before this class a payment could be recorded on a draft invoice, on a paid one, for more than was owed, and on an invoice already
 * flagged as needing a credit note.
 */
public final class RecAgencyPaymentRules {

    /** An invoice takes payments only once it has been sent, and until it is fully paid. */
    public static final Set<String> PAYABLE_STATUSES = Set.of("SENT", "PARTIAL", "OVERDUE");

    private RecAgencyPaymentRules() {}

    public static void check(String status, boolean creditNoteRequired, BigDecimal balance, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new HandyFlowException("The payment amount must be more than zero", HttpStatus.BAD_REQUEST, "INVALID_AMOUNT");
        }
        if ("PAID".equals(status)) {
            throw new HandyFlowException("This invoice is already paid in full", HttpStatus.CONFLICT, "ALREADY_PAID");
        }
        if ("CREDITED".equals(status)) {
            throw new HandyFlowException("This invoice has been credited in full and takes no payments", HttpStatus.CONFLICT, "INVOICE_CREDITED");
        }
        if (!PAYABLE_STATUSES.contains(status)) {
            throw new HandyFlowException("Send the invoice before recording a payment: it is " + status,
                    HttpStatus.CONFLICT, "INVOICE_NOT_SENT");
        }
        if (creditNoteRequired) {
            throw new HandyFlowException(
                    "This invoice is waiting for a credit note after a guarantee failure. Resolve that before recording payments",
                    HttpStatus.CONFLICT, "CREDIT_NOTE_PENDING");
        }
        if (amount.compareTo(balance) > 0) {
            throw new HandyFlowException("The payment is more than the outstanding balance of " + balance.toPlainString(),
                    HttpStatus.CONFLICT, "OVERPAYMENT");
        }
    }
}
