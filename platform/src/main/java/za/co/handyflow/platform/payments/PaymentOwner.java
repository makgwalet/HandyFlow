package za.co.handyflow.platform.payments;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** The module that is owed the money, for example billing for a subscription invoice. It decides what a payment means; payments only reports it. */
public interface PaymentOwner {

    /** For example SUBSCRIPTION_INVOICE. */
    String kind();

    record Paid(UUID tenantId, UUID ownerId, UUID paymentId, String reference, BigDecimal amount, LocalDate on) {}

    record Refunded(UUID tenantId, UUID ownerId, UUID paymentId, UUID refundId, BigDecimal amount, String reason, UUID requestedBy, UUID approvedBy, boolean selfApproved) {}

    /**
     * Money was received, confirmed by the provider. Runs in the transaction that records the payment, exactly once for a payment.
     *
     * @return null when it was put against what was owed, otherwise a short reason why it does not fit; a person then decides. It must not throw for that.
     */
    String paid(Paid p);

    /** Money that was put against something was returned. Same transaction as the refund's own record. */
    void refunded(Refunded r);

    /** After the commit, for messages. {@code failure} is null for a success; {@code actionUrl} is set when the payer must confirm with the bank. */
    default void told(UUID tenantId, UUID ownerId, boolean automatic, boolean success, String failure, String actionUrl) {}
}
