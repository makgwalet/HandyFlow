package za.co.handyflow.platform.crm;

import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * CrmFacade — public API of the CRM module.
 *
 * This interface lives in the MODULE ROOT package (not in application.internal).
 * WHY? Because this is what other modules import.  The internal package
 * contains implementation details that only CRM itself should see.
 *
 * RULE: Every method on this interface must return either:
 * - A primitive/String/UUID (no domain objects crossing module boundaries)
 * - A shared DTO (CustomerSummary is in the shared CRM public package)
 * - void
 *
 * WHY? If BookingService received a Customer entity, it would depend on
 * CRM's domain model.  Changes to Customer would then require changes in
 * Bookings — that's tight coupling, the thing we're trying to avoid.
 */
public interface CrmFacade {

    /** Look up a customer visible to queries. Returns empty if not found or deleted. */
    Optional<CustomerSummary> findCustomerById(TenantId tenantId, UUID customerId);

    /**
     * Active customers whose name equals the given name, ignoring case and surrounding spaces. Used to match free-text
     * client names to customer records: more than one result means the name is ambiguous and must not be guessed.
     */
    List<CustomerSummary> findCustomersByExactName(TenantId tenantId, String name);

    /** Active customers (including blocked ones) whose email equals the given address, ignoring case and spaces. More than one means ambiguous. */
    List<CustomerSummary> findCustomersByEmail(TenantId tenantId, String email);

    /**
     * Active customers whose name, email or phone starts with the given text (case ignored), at most {@code limit}
     * (never more than 10), by name. For a type-ahead picker. Text under two characters returns nothing.
     */
    List<CustomerSummary> searchActiveCustomers(TenantId tenantId, String text, int limit);

    /** Quick existence check without loading the full entity. */
    boolean customerExists(TenantId tenantId, UUID customerId);

    /**
     * NEW: lists active customers with a usable email address for this
     * tenant — for modules that need to enumerate the whole customer base,
     * not just look up one at a time. findCustomerById/customerExists above
     * only support single lookups; this was the missing piece behind
     * Marketing's contact sync reading directly from the `customers` table
     * via raw SQL instead of through this facade — there was previously no
     * facade method that let it do otherwise.
     */
    List<CustomerSummary> findActiveCustomersWithEmail(TenantId tenantId);

    /**
     * Notify CRM that a booking was created for this customer.
     * CRM records this on the customer's activity timeline.
     * Called by BookingService after successfully persisting a booking.
     */
    void notifyBookingLinked(TenantId tenantId, UUID customerId, UUID bookingId, UUID triggeredBy);

    /**
     * FIX: backlog 4.6 (Piece A) — records an automatic communication
     * (e.g. a quote or invoice email HandyFlow itself sent) on the
     * customer's communication log — the same log
     * CustomerCommunicationService already backs for manual entries,
     * now also reachable from other modules. type/direction are plain
     * Strings, not CustomerCommunication's own Type/Direction enums —
     * this facade's own class doc already states domain objects can't
     * cross module boundaries; CrmFacadeImpl converts internally.
     * Valid type values: CALL, EMAIL, MEETING, WHATSAPP, SMS, OTHER.
     * Valid direction values: INBOUND, OUTBOUND.
     * <p>
     * Best-effort by design — implementations should not let a logging
     * failure propagate as an exception the caller has to handle
     * specially; callers already wrap their own outbound-email blocks
     * in try/catch for exactly this "don't let a side-effect failure
     * look like the real action failed" reason.
     */
    void logCommunication(TenantId tenantId, UUID customerId, String type, String direction,
                          String summary, java.time.Instant occurredAt, UUID triggeredBy);

    /**
     * Notify CRM that a quote was raised for this customer. Recorded on the customer's
     * timeline; does nothing if the customer no longer exists. triggeredBy may be null (system).
     */
    void notifyQuoteLinked(TenantId tenantId, UUID customerId, UUID quoteId, UUID triggeredBy);

    /**
     * Notify CRM that an invoice was raised for this customer.
     * CRM records this on the customer's activity timeline.
     */
    void notifyInvoiceLinked(TenantId tenantId, UUID customerId, UUID invoiceId, UUID triggeredBy);

    /**
     * Notify CRM that a customer's marketing email consent changed (opted in
     * or out, via the Marketing module). Recorded on the customer's activity
     * timeline — same cross-module Customer 360 mechanism
     * notifyBookingLinked/notifyInvoiceLinked already provide, just for
     * consent changes instead of bookings/invoices. This is a lightweight
     * timeline entry for visibility — see the two methods below for the
     * actual POPIA-compliance consent record.
     *
     * @param triggeredBy the userId who acted, if any — null for a
     *                     recipient-initiated unsubscribe (there's no
     *                     HandyFlow user to attribute it to), matching the
     *                     same "can be null for system/import" convention
     *                     already used by triggeredBy on the two methods
     *                     above.
     */
    void notifyMarketingConsentChanged(TenantId tenantId, UUID customerId,
                                       boolean optedIn, UUID triggeredBy);

    /**
     * NEW: records a formal POPIA Section 11 consent grant specifically for
     * marketing purposes. Always creates a dedicated consent record whose
     * purposes are exactly {"MARKETING"} — deliberately never appended to
     * or bundled with any broader existing consent record. CustomerConsent
     * has no way to add/remove a single purpose from a multi-purpose
     * record, and withdraw() revokes the whole record — bundling marketing
     * into a broader consent would make it impossible to later withdraw
     * marketing consent without also revoking whatever else that record
     * covers (e.g. consent to process the customer's booking/service data).
     *
     * @param source   Marketing's own free-text opt-in source (e.g.
     *                 "IMPORT", "FORM", "MANUAL") — mapped to
     *                 CustomerConsent's constrained ConsentSource enum on
     *                 the CRM side; the original string is preserved in
     *                 the consent's evidence field regardless of how it
     *                 was mapped.
     */
    void recordMarketingConsentGranted(TenantId tenantId, UUID customerId, String source);

    /**
     * NEW: withdraws the customer's active marketing-only consent record,
     * if one exists. Only ever touches a record whose purposes are exactly
     * {"MARKETING"} — never a broader record, for the same reason
     * described on recordMarketingConsentGranted above. A no-op if no such
     * record exists (e.g. the customer was never granted marketing consent
     * through this mechanism in the first place).
     */
    void withdrawMarketingConsent(TenantId tenantId, UUID customerId, String reason);

    /**
     * The id of the customer's active consent record when it is not withdrawn, not past its retention date, and covers {@code purpose}; otherwise
     * empty. Lets another module (POS loyalty) check a recorded consent without seeing CRM's entities. The default answer is "no consent", so a
     * stand-in that does not override it can never let anything through.
     */
    default Optional<UUID> activeConsentFor(TenantId tenantId, UUID customerId, String purpose) { return Optional.empty(); }
}
