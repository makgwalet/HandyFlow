package za.co.handyflow.platform.paymentevents;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * A module that owns payments says here which payment references are its own (patch 1018). Implement it in the module that owns the payment,
 * for example Events for a ticket payment, and register it as a Spring bean; the intake never looks inside another module.
 *
 * <p>It answers a yes or no for one company, one provider and one reference. It must not change anything. If two modules both answer yes the
 * event is left UNMATCHED for a person, never guessed. Matching only records who owns the event; it does not pay, refund or post anything.
 * No module implements this yet, so nothing matches today.
 */
public interface PaymentEventMatcher {

    /** A short capital-letter code for the module, such as EVENTS (capital letters, digits and underscores, 2 to 40 characters). */
    String module();

    /** True when this module recognises the reference as one of its own payments for that company. */
    boolean owns(UUID tenantId, String provider, String paymentReference);

    /** What the owning module knows about a payment: its state word (for example PENDING or PAID) and the amount it asked for. */
    record Expectation(String state, BigDecimal amountDue) {}

    /**
     * Read only, used to show a person what a matched notification WOULD mean (patch 1020). Empty when the module cannot say. It must not change anything.
     */
    default Optional<Expectation> expectation(UUID tenantId, String provider, String paymentReference) { return Optional.empty(); }

    /** What the owning module did when told a payment was received (patch 1024): a short capital-letter code, such as APPLIED_PAID. */
    record PaidResult(String outcome) {}

    /**
     * Applies "money was received" to the payment, only when a person has confirmed it and the provider has been asked (patch 1024). The module keeps its own rules:
     * it may still refuse, or flag the payment for a refund decision, instead of paying it. {@code eventKey} is stable for this one stored event, so asking
     * twice does nothing twice. Never called for a refund or reversal. Empty means the module cannot apply it, and nothing was changed.
     */
    default Optional<PaidResult> applyPaid(UUID tenantId, String provider, String paymentReference, String eventKey, BigDecimal amountReceived, String bodySha256) { return Optional.empty(); }
}
