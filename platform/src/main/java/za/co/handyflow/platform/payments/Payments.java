package za.co.handyflow.platform.payments;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What other modules may ask of payments. */
public interface Payments {

    /** False until a provider is chosen and has its keys. */
    boolean available();

    /** Card brand and last four digits are all that is kept to recognise it. */
    record Method(UUID id, String brand, String last4, Instant savedAt) {}

    /** @param status CREATED, PENDING, UNKNOWN, SUCCEEDED, FAILED or REVIEW */
    record Payment(UUID id, UUID tenantId, UUID ownerId, String reference, String status, String failure, String actionUrl, boolean automatic, Instant createdAt) {}

    record Session(String reference, String url) {}

    /** The company's saved card, or null. */
    Method method(UUID tenantId);

    /**
     * A page where the company pays and saves its card. {@code consent}: the person agreed that this card may be charged for later invoices; without it the
     * card is used once and not saved. {@code ownerId} null only checks a card with R1.00, which is then up for refund.
     * The payer comes back to {@code returnUrl?payment=reference}; that only means "ask the provider", see {@link #check}.
     */
    Session startSession(UUID tenantId, String ownerKind, UUID ownerId, BigDecimal amount, String email, String returnUrl, boolean consent, UUID user);

    /** Charges the saved card. Refuses when an earlier charge for the same thing has no answer yet. Does not throw when the card is declined: see the status. */
    Payment charge(UUID tenantId, String ownerKind, UUID ownerId, BigDecimal amount, boolean automatic, UUID by);

    /** Asks the provider about one of the company's payments, for example after the payer came back in the browser. 404 for another company's. */
    Payment check(UUID tenantId, String reference);

    /** @param ownerId what the refunded payment was for @param at when it was paid back, or approved while it is on its way */
    record Refund(UUID id, UUID ownerId, BigDecimal amount, boolean done, Instant at) {}

    /** The company's refunds that were approved: paid back or on their way. Newest first, at most 200. */
    List<Refund> refunds(UUID tenantId);

    void removeMethod(UUID tenantId, UUID methodId, UUID user);

    /** Every charge of a saved card for something, oldest first. */
    List<Payment> charges(String ownerKind, UUID ownerId);

    /** Which of these companies have a saved card that works with the keys in use. */
    Collection<UUID> withMethod(Collection<UUID> tenants);

    // ── For HandyFlow staff ──────────────────────────────────────────────────────

    List<Map<String, Object>> payments(UUID ownerId, int page, int size);

    UUID requestRefund(UUID paymentId, BigDecimal amount, String reason, UUID by, String byEmail);

    /** Someone other than the person who asked, unless only one person can approve money; then it is allowed and marked. Returns the refund's status. */
    String decideRefund(UUID refundId, boolean approve, UUID by, String byEmail);

    List<Map<String, Object>> refundsWaiting();

    List<Map<String, Object>> reviews();

    void closeReview(UUID id, String note, UUID by, String byEmail);
}
