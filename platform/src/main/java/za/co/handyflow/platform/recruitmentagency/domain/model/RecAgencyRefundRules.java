package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/** What may be refunded to a client: only money they overpaid after a credit note, never more than is still owed to them. */
public final class RecAgencyRefundRules {

    public static final Set<String> METHODS = Set.of("EFT", "CARD", "CASH", "OTHER");

    private RecAgencyRefundRules() {}

    public static void check(BigDecimal refundDue, BigDecimal amount, String method, LocalDate refundedOn, LocalDate today) {
        if (amount == null || amount.signum() <= 0) {
            throw new HandyFlowException("Enter the amount to refund", HttpStatus.BAD_REQUEST, "INVALID_REFUND");
        }
        if (method == null || !METHODS.contains(method)) {
            throw new HandyFlowException("Choose how the refund was paid", HttpStatus.BAD_REQUEST, "INVALID_REFUND_METHOD");
        }
        if (refundedOn == null || refundedOn.isAfter(today)) {
            throw new HandyFlowException("The refund date cannot be in the future", HttpStatus.BAD_REQUEST, "INVALID_REFUND_DATE");
        }
        if (refundDue == null || refundDue.signum() <= 0) {
            throw new HandyFlowException("Nothing is owed back to this client on this invoice", HttpStatus.CONFLICT, "NO_REFUND_DUE");
        }
        if (amount.compareTo(refundDue) > 0) {
            throw new HandyFlowException("The most you can refund on this invoice is R " + refundDue.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                    HttpStatus.CONFLICT, "REFUND_TOO_LARGE");
        }
    }
}
