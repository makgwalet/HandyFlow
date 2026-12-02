package za.co.handyflow.platform.invoicing.application;

import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public entry point for other modules that need invoice data — matches
 * the same pattern AccountingFacade/CrmFacade already established (DTOs
 * only, never the Invoice entity or InvoiceRepository itself).
 * <p>
 * WHY THIS WAS EMPTY UNTIL NOW: this interface existed as a placeholder
 * with no methods. Meanwhile, accounting.application.internal.AccountingService
 * reached directly into invoicing.domain.repository.InvoiceRepository and
 * invoicing.domain.model.Invoice for getVat201() and getArAging() — a
 * real boundary violation (see HandyFlow BOS Discovery doc, Section 15/
 * 26.4/31.5), the same shape as the Expenses->Accounting JDBC violation
 * that was fixed earlier in this engagement, just via a Java import
 * instead of raw SQL. This facade is the fix: exactly the two read
 * operations AccountingService actually calls, nothing more.
 * <p>
 * DESIGN NOTE: getVat201() only ever aggregates invoice totals (sum of
 * VAT, sum of subtotal, count) — it never needed individual invoices
 * past that, so getVatSummary() returns the aggregate directly rather
 * than a List<Invoice> for the caller to sum itself. getArAging(), by
 * contrast, genuinely needs per-invoice detail (for bucketing and the
 * customer-name lookup accounting already does via CrmFacade), so
 * findOutstandingInvoices() returns one summary DTO per invoice — still
 * never the entity itself.
 */
public interface InvoicingFacade {

    /**
     * Aggregated VAT figures for all VAT-relevant invoices issued/created
     * in the given date range (same status/date filtering
     * InvoiceRepository.findAllForVat() already applies — see that
     * query's own comments for exactly which invoice statuses and which
     * date field, issued_at vs. created_at, count).
     */
    VatSummary getVatSummary(TenantId tenantId, LocalDate from, LocalDate to);

    /**
     * One summary per currently-outstanding invoice (ISSUED,
     * PARTIALLY_PAID, or OVERDUE — same filter
     * InvoiceRepository.findOutstandingForTenant() already applies),
     * ordered by due date ascending. Callers needing AR aging buckets or
     * per-invoice detail use this; callers only needing totals should
     * prefer a narrower method if one is added later rather than summing
     * this list themselves.
     */
    List<OutstandingInvoiceSummary> findOutstandingInvoices(TenantId tenantId);

    /**
     * @param invoiceCount     number of invoices included in the range
     * @param totalSubtotal    sum of subtotal (ex-VAT) across those invoices
     * @param totalOutputVat   sum of VAT total across those invoices
     */
    record VatSummary(int invoiceCount, BigDecimal totalSubtotal, BigDecimal totalOutputVat) {}

    /**
     * @param id               invoice id
     * @param invoiceNumber    e.g. "INV-00042"
     * @param customerId       null for walk-in invoices — see walkinClientName in that case
     * @param walkinClientName only populated when customerId is null
     * @param dueDate          may be null (some invoices have no due date set)
     * @param total            invoice total including VAT
     * @param amountPaid       may be null — treat as zero, matching AccountingService's
     *                         existing null-handling for this exact field
     */
    record OutstandingInvoiceSummary(
            UUID id,
            String invoiceNumber,
            UUID customerId,
            String walkinClientName,
            LocalDate dueDate,
            BigDecimal total,
            BigDecimal amountPaid,
            // Finance patch F8: credit notes applied; what is still owed is total - amountPaid - creditedAmount.
            BigDecimal creditedAmount
    ) {
        /** Paid plus credited: what no longer needs collecting. */
        public BigDecimal settled() {
            return (amountPaid != null ? amountPaid : BigDecimal.ZERO).add(creditedAmount != null ? creditedAmount : BigDecimal.ZERO);
        }
    }

    // ---- Read-only sale lines (ADR-001, W2): lets Agriculture link invoice lines to production without owning any sales data ----

    /**
     * One invoice line with the context needed to attribute its revenue. Strictly read-only: nothing here lets another module create or change a sale.
     *
     * @param invoiceStatus   the InvoiceStatus name (DRAFT, ISSUED, PARTIALLY_PAID, PAID, OVERPAID, OVERDUE, CANCELLED); the caller decides which count
     * @param customerName    the customer's name, or the walk-in client's name; null if neither is known
     * @param issuedAt        null until the invoice is issued
     * @param lineTotal       the line's total EXCLUDING VAT
     * @param invoiceSubtotal the whole invoice's subtotal excluding VAT
     * @param creditedSubtotal credit notes issued against the invoice, excluding VAT. Credit notes belong to the invoice, not to a line.
     */
    record SaleLine(
            UUID invoiceId,
            String invoiceNumber,
            String invoiceStatus,
            UUID customerId,
            String customerName,
            Instant issuedAt,
            String currency,
            UUID lineItemId,
            String description,
            String unit,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal lineTotal,
            BigDecimal invoiceSubtotal,
            BigDecimal creditedSubtotal
    ) {}

    /** A single invoice line, or empty if it does not exist for this tenant (or its invoice was deleted). */
    Optional<SaleLine> findSaleLine(TenantId tenantId, UUID lineItemId);

    /** The lines with these ids; ids that do not exist are simply absent from the result. */
    List<SaleLine> findSaleLines(TenantId tenantId, Collection<UUID> lineItemIds);

    /**
     * Lines of invoices ISSUED in [from, to) whose status is one of {@code statuses}, newest invoice first. {@code maxInvoices} caps the invoices
     * read (not the lines), at most 500.
     */
    List<SaleLine> searchSaleLines(TenantId tenantId, Instant from, Instant to, Collection<String> statuses, int maxInvoices);

    /** One invoice line's revenue, VAT-exclusive, with the kind of catalogue item it was sold from (null for a typed-in line). */
    record RevenueLine(String itemType, BigDecimal amount) {}

    /**
     * The revenue lines of an invoice, so accounting can post each kind of sale to its own income account. Empty when the
     * invoice is not found; the default exists so other implementations (tests) need not provide it.
     */
    default List<RevenueLine> revenueLines(TenantId tenantId, UUID invoiceId) { return List.of(); }

    // ---- Draft invoices raised by other modules (Earthmoving hire charges) ----

    /** One line of a draft invoice. {@code vatRate} is a percentage, for example 15.00. */
    record DraftInvoiceLine(String description, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal vatRate) {}

    /** A draft invoice for an existing customer. {@code dueDate} may be null. */
    record DraftInvoice(UUID customerId, String title, String notes, LocalDate dueDate, List<DraftInvoiceLine> lines) {}

    record DraftInvoiceResult(UUID id, String invoiceNumber, BigDecimal subtotal, BigDecimal vatTotal, BigDecimal total) {}

    /**
     * Creates an invoice in DRAFT and nothing more: it is never issued here, so nobody is billed until a person reviews and
     * issues it in Invoicing. The customer must belong to the tenant and there must be at least one line.
     *
     * @throws IllegalArgumentException if the customer is unknown to the tenant, there are no lines, or a line is invalid
     */
    DraftInvoiceResult createDraftInvoice(TenantId tenantId, DraftInvoice request);

    // ---- The company's VAT treatment (effective-dated), for modules that supply taxable lines ----

    /**
     * The company's VAT treatment on a day. {@code ratePercent} is the standard rate for a registered company and zero for one that is not.
     * {@code configured} is false when the company has not set it: it is then treated as registered at the platform rate, as before.
     */
    record VatTreatment(boolean registered, BigDecimal ratePercent, boolean configured, LocalDate effectiveFrom) {}

    VatTreatment vatTreatment(TenantId tenantId, LocalDate on);

    // ---- Draft quotes raised by other modules (Creative proposals) ----

    /** One line of a draft quote. The VAT rate is decided by the company's VAT status and the catalogue item, not by the caller. */
    record DraftQuoteLine(UUID catalogueItemId, String description, String unit, BigDecimal quantity, BigDecimal unitPrice) {}

    /** A draft quote for an existing customer. */
    record DraftQuote(UUID customerId, String title, String notes, List<DraftQuoteLine> lines) {}

    record DraftQuoteResult(UUID id, String quoteNumber, BigDecimal subtotal, BigDecimal vatTotal, BigDecimal total) {}

    /**
     * Creates a quote in DRAFT and nothing more: it is never sent here, so the client hears nothing until a person reviews and sends it in Invoicing.
     *
     * @throws IllegalArgumentException if the customer is unknown to the tenant, there are no lines, or a line is invalid
     */
    DraftQuoteResult createDraftQuote(TenantId tenantId, DraftQuote request);

    /** How much of a quote has been invoiced so far, as percentages of the whole quote. */
    record QuoteBillingInfo(BigDecimal billedPercent, BigDecimal remainingPercent) {}

    /**
     * Invoices an ACCEPTED quote, whole ({@code percent} null) or a part of it such as a deposit, and returns the new invoice's id. The invoice follows
     * Invoicing's own rules for quote billing; nothing is issued here.
     *
     * @throws IllegalStateException if the quote is not accepted or the percentage cannot be billed
     * @throws IllegalArgumentException if the quote does not exist for this tenant
     */
    UUID invoiceQuote(TenantId tenantId, UUID quoteId, BigDecimal percent);

    /** What has been invoiced of this tenant's quote, or empty if the quote does not exist or was deleted. */
    Optional<QuoteBillingInfo> findQuoteBilling(TenantId tenantId, UUID quoteId);

    /** The QuoteStatus name (DRAFT, SENT, ACCEPTED, REJECTED, EXPIRED, INVOICED) of this tenant's quote, or empty if it does not exist or was deleted. */
    Optional<String> findQuoteStatus(TenantId tenantId, UUID quoteId);

    /**
     * The token of the quote's public page (/q/{token}), only once the quote has been sent to the customer (SENT, ACCEPTED or INVOICED).
     * Empty for a draft or expired quote, or one that does not exist.
     */
    default Optional<java.util.UUID> findQuotePublicToken(TenantId tenantId, UUID quoteId) { return Optional.empty(); }

    /** The InvoiceStatus name (DRAFT, ISSUED, ... CANCELLED) of this tenant's invoice, or empty if it does not exist or was deleted. */
    Optional<String> findInvoiceStatus(TenantId tenantId, UUID invoiceId);

    // ---- Settlement of invoices another module raised (Fuel account statements) ----

    /**
     * Where one invoice stands. Read only. {@code amountPaid} and {@code creditedAmount} may be null: treat as zero.
     * What is still owed is total - amountPaid - creditedAmount.
     */
    record InvoiceSummary(UUID id, String invoiceNumber, String status, Instant issuedAt, BigDecimal total, BigDecimal amountPaid, BigDecimal creditedAmount) {}

    /** The invoices with these ids (at most 500); ids that do not exist for this tenant are simply absent. */
    List<InvoiceSummary> findInvoiceSummaries(TenantId tenantId, Collection<UUID> invoiceIds);
}
