package za.co.handyflow.platform.payments;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * One payment provider. Implement it as a bean and name it in handyflow.payments.provider.
 *
 * No method may log a key, a token, a request body or a response body. A call that gets no clear answer (timeout, connection lost, server error)
 * throws {@link NoAnswer}: the money may have moved, so the caller must look the payment up and never simply try again.
 */
public interface PaymentProvider {

    /** Capital letters, for example PAYSTACK. */
    String code();

    /** False when a key is missing or wrong: then nothing is offered and nothing is charged. */
    boolean configured();

    /** True with live keys, false in test mode. A payment made in one mode never settles in the other. */
    boolean live();

    /** A page of the provider where the payer enters the card. HandyFlow never sees it. */
    Session createMethodSession(SessionRequest r);

    /** Charges a saved card. */
    Outcome charge(ChargeRequest r);

    RefundOutcome refund(RefundRequest r);

    /** Proves that a notification is genuine and fresh, and reads it. Throws {@link NotGenuine} otherwise. */
    Event verifyEvent(Map<String, String> headers, byte[] body, Instant now);

    /** What the provider itself says about a payment. The only thing that ever marks a payment as paid. */
    Outcome lookup(String reference);

    record SessionRequest(String reference, BigDecimal amount, String currency, String email, String returnUrl, Map<String, String> metadata) {}

    record Session(String url) {}

    record ChargeRequest(String reference, BigDecimal amount, String currency, String email, String token, Map<String, String> metadata) {}

    /** @param ownReference our id of the refund @param paymentReference our reference of the payment */
    record RefundRequest(String ownReference, String paymentReference, BigDecimal amount, String currency, String note) {}

    enum State { SUCCEEDED, FAILED, PENDING, NOT_FOUND }

    /**
     * @param metadata  what we sent with the payment, as the provider returns it
     * @param failure   a short reason in the provider's words, for example "Insufficient Funds"
     * @param actionUrl where the payer must confirm with their bank, or null
     * @param card      the card used, when it can be charged again; otherwise null
     */
    record Outcome(State state, BigDecimal amount, String currency, boolean live, Map<String, String> metadata, String failure, String actionUrl, Card card) {
        public static Outcome of(State s, String failure) { return new Outcome(s, null, null, false, Map.of(), failure, null, null); }
    }

    /** @param token what charges the card again @param fingerprint the provider's fixed identifier for the card @param last4 for the payer to recognise it */
    record Card(String token, String fingerprint, String brand, String last4) {
        @Override public String toString() { return "Card[hidden]"; }
    }

    enum RefundState { DONE, PENDING, FAILED }

    record RefundOutcome(RefundState state, String providerRefundId, String failure) {}

    enum EventKind { PAYMENT, REFUND, DISPUTE, OTHER }

    /**
     * @param key          the same for every delivery of the same event
     * @param reference    our payment reference, or null
     * @param refund       for REFUND, else null @param refundId the provider's id, if it gives one @param refundAmount in rand
     * @param redactedBody only fields on a list of harmless ones; everything else is taken out
     */
    record Event(String key, String type, EventKind kind, String reference, Boolean live, RefundState refund, String refundId, BigDecimal refundAmount, String redactedBody) {}

    /** The provider gave no clear answer. The payment may or may not have happened. */
    class NoAnswer extends RuntimeException {
        public NoAnswer(String message) { super(message); }
    }

    class NotGenuine extends RuntimeException {
        public NotGenuine(String message) { super(message); }
    }
}
