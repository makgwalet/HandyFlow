package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.invoicing.domain.model.*;
import za.co.handyflow.platform.invoicing.domain.repository.*;
import za.co.handyflow.platform.invoicing.dto.*;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.UserContext;
import za.co.handyflow.platform.shared.VatRateProvider;
import org.springframework.beans.factory.annotation.Value;
import za.co.handyflow.platform.identity.TenantEmailBrandingFacade;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.EmailService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * FIX: backlog 4.6 (Piece A) — two fixes in this pass.
 * sendQuote() had a broken logCommunication() call referencing
 * invoiceNumber/customerName, neither of which exist in this method's
 * scope (those belong to convertToInvoice()) — a straightforward
 * copy-paste that would not have compiled. Corrected to this method's
 * own real variables (quote.getQuoteNumber(), clientName).
 * convertToInvoice()'s own email block, the one call site I originally
 * had fully confirmed, never actually had the call added at all —
 * added now.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuoteService {

    // Hard invoice cap (see UsageCapFacade).
    private final za.co.handyflow.platform.usage.UsageCapFacade usageCap;

    private final QuoteRepository quoteRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    private final InvoiceRepository invoiceRepository;
    private final CrmFacade crmFacade;
    private final CatalogueFacade catalogueFacade;
    private final QuoteNumberGenerator quoteNumberGenerator;
    private final InvoiceNumberGenerator invoiceNumberGenerator;
    private final TenantFacade tenantFacade;
    private final TenantEmailBrandingFacade tenantEmailBrandingFacade;
    private final EmailService emailService;
    private final CustomerMailer mailer;
    private final InvoicePdfService invoicePdfService;
    private final QuotePdfService quotePdfService;
    private final InvoicePaymentTermsResolver paymentTermsResolver;

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    /** Optional so the constructor other code and tests use is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CatalogueSaleCheck saleCheck;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    // A quote is not a supply: its lines are re-rated to the VAT rate in force on the day the invoice is issued.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private VatRerate vatRerate;

    private LocalDate today(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId); }

    private final StaffNotifier staffNotifier;
    // FIX (VAT sweep, module 2): replaces two independent
    // new BigDecimal("15.00") fallbacks below — see VatRateProvider's own
    // Javadoc for the fuller "scattered across the codebase" finding
    // this closes.
    private final VatRateProvider vatRateProvider;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    /** Field-injected so the constructor stays as it was; absent only in a hand-built service (tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DocumentVatPolicy vatPolicy;

    /** The quotes of the given branches only (a person limited to those branches), newest first. */
    @Transactional(readOnly = true)
    public Page<QuoteResponse> getQuotesInBranches(TenantId tenantId, java.util.List<UUID> branchIds, Pageable pageable) {
        String in = String.join(",", java.util.Collections.nCopies(branchIds.size(), "?"));
        java.util.List<Object> p = new java.util.ArrayList<>();
        p.add(tenantId.getValue());
        p.addAll(branchIds);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM quotes WHERE tenant_id = ? AND deleted_at IS NULL AND branch_id IN (" + in + ")", Long.class, p.toArray());
        int size = Math.max(1, Math.min(pageable.getPageSize(), 200));
        p.add(size);
        p.add(pageable.getPageNumber() * (long) size);
        java.util.List<UUID> ids = jdbc.queryForList("SELECT id FROM quotes WHERE tenant_id = ? AND deleted_at IS NULL AND branch_id IN (" + in
                + ") ORDER BY created_at DESC LIMIT ? OFFSET ?", UUID.class, p.toArray());
        java.util.List<QuoteResponse> rows = new java.util.ArrayList<>();
        for (UUID id : ids) quoteRepository.findActiveById(tenantId, id).ifPresent(q -> rows.add(toResponse(q)));
        return new org.springframework.data.domain.PageImpl<>(rows, pageable, total == null ? 0 : total);
    }

    @Transactional(readOnly = true)
    public Page<QuoteResponse> getQuotes(TenantId tenantId, Pageable pageable) {
        return quoteRepository.findAllActive(tenantId, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public QuoteResponse getQuote(TenantId tenantId, UUID id) {
        return quoteRepository.findActiveById(tenantId, id)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Quote", id.toString()));
    }

    @Transactional
    public QuoteResponse createQuote(TenantId tenantId, CreateQuoteRequest request) {

        boolean hasCustomer = request.customerId() != null;
        boolean hasWalkin   = request.walkinClientName() != null
                && !request.walkinClientName().isBlank();

        if (!hasCustomer && !hasWalkin) {
            throw new IllegalArgumentException(
                    "Either a customer must be selected or a walk-in client name must be provided"
            );
        }

        if (hasCustomer && !crmFacade.customerExists(tenantId, request.customerId())) {
            throw new ResourceNotFoundException("Customer",
                    request.customerId().toString());
        }
        za.co.handyflow.platform.crm.CustomerGate.requireNotBlocked(crmFacade, tenantId, request.customerId());

        String quoteNumber = quoteNumberGenerator.next(tenantId);

        Quote quote = Quote.create(
                tenantId,
                request.customerId(),
                quoteNumber,
                request.title(),
                request.walkinClientName(),
                request.walkinClientEmail(),
                request.walkinClientPhone()
        );

        quoteRepository.save(quote);
        if (hasCustomer) {
            // Put it on the customer's timeline. A timeline failure must not fail the quote.
            try {
                crmFacade.notifyQuoteLinked(tenantId, request.customerId(), quote.getId(), null);
            } catch (RuntimeException e) {
                log.warn("Could not record quote={} on the customer timeline: {}", quoteNumber, e.getMessage());
            }
        }
        log.info("Created quote={} tenant={} walkin={}",
                quoteNumber, tenantId, !hasCustomer);
        return toResponse(quote);
    }

    @Transactional
    public QuoteResponse addLineItem(TenantId tenantId, UUID quoteId,
                                     AddLineItemRequest request) {
        Quote quote = findActiveQuote(tenantId, quoteId);
        if (saleCheck != null) {
            String saleProblem = saleCheck.problem(tenantId, java.util.List.of(request), false);
            if (saleProblem != null) throw new IllegalArgumentException(saleProblem);
        }

        // The company's VAT status decides the rate, not the request (a company that is not registered must not charge VAT).
        BigDecimal vatRate;
        if (vatPolicy != null) {
            vatRate = vatPolicy.rateFor(tenantId, request);
        } else {
            vatRate = request.vatRate();
            if (request.catalogueItemId() != null && vatRate == null) {
                vatRate = catalogueFacade.findItemById(tenantId, request.catalogueItemId())
                        .map(item -> item.vatRate()).orElse(vatRateProvider.ratePercent());
            }
            if (vatRate == null) vatRate = vatRateProvider.ratePercent();
        }

        QuoteLineItem lineItem = QuoteLineItem.create(
                quote, tenantId,
                request.catalogueItemId(),
                request.description(),
                request.unit(),
                request.quantity(),
                request.unitPrice(),
                vatRate,
                quote.getLineItems().size()
        );

        quote.addLineItem(lineItem);
        quoteRepository.save(quote);
        return toResponse(quote);
    }

    /**
     * Emails the quote PDF directly to the client (external recipient,
     * bypasses NotificationService — see StaffNotifier's Javadoc) and
     * raises an IN_APP entry for staff. The email now includes a public
     * accept/reject link (see acceptUrl below) using the quote's own
     * publicAccessToken — no login required for the client to respond.
     */
    @Transactional
    public QuoteResponse sendQuote(TenantId tenantId, UUID quoteId) {
        Quote quote = findActiveQuote(tenantId, quoteId);
        if (quote.getStatus() == QuoteStatus.DRAFT) usageCap.requireQuoteCapacity(tenantId);   // quote cap (off until rollout is approved)
        quote.send();
        quoteRepository.save(quote);
        log.info("Sent quote={} expires={}", quoteId, quote.getExpiresAt());

        try {
            String clientEmail = resolveClientEmail(quote, tenantId);
            if (clientEmail != null && !clientEmail.isBlank()) {
                String clientName = resolveClientName(quote, tenantId);
                tenantFacade.findTenantDetails(tenantId).ifPresent(tenant -> {
                    byte[] pdfBytes = quotePdfService.generateQuotePdf(quote.getId(), tenantId);
                    String amount = za.co.handyflow.platform.shared.document.DocumentFormat.money(quote.getTotal());
                    String acceptUrl = frontendUrl + "/q/" + quote.getPublicAccessToken();
                    mailer.send(tenantId, EmailOutboxService.DocRef.quote(quote.getId(), "QUOTE"), clientEmail,
                            "Quote " + quote.getQuoteNumber() + " from " + tenant.companyName(),
                            InvoiceEmails.quoteSent(tenant.companyName(), clientName, quote.getQuoteNumber(), amount, acceptUrl),
                            java.util.List.of(new EmailService.Attachment(quote.getQuoteNumber() + ".pdf", pdfBytes, "application/pdf")));
                    // FIX: backlog 4.6 (Piece A) — corrected: the previous
                    // version of this call referenced invoiceNumber/
                    // customerName, neither of which exist in this
                    // method — those belong to convertToInvoice(), not
                    // sendQuote(). Uses this method's own real variables.
                    // Logs this outbound quote email onto the customer's
                    // communication log automatically, same log
                    // CustomerCommunicationService already backs for
                    // manual entries. Only when quote.getCustomerId() is
                    // real — a walk-in quote's client email has nothing
                    // to log against.
                    if (quote.getCustomerId() != null) {
                        crmFacade.logCommunication(tenantId, quote.getCustomerId(),
                                "EMAIL", "OUTBOUND",
                                "Quote " + quote.getQuoteNumber() + " emailed to " + clientName,
                                java.time.Instant.now(), UserContext.getCurrentUserId());
                    }
                });
            } else {
                log.warn("Quote={} marked SENT but no client email on file — PDF not emailed", quoteId);
            }
        } catch (Exception e) {
            log.warn("Quote-sent email not delivered for quote={}: {}", quoteId, e.getMessage());
        }

        staffNotifier.notify(tenantId, NotificationType.QUOTE_SENT,
                "Quote sent: " + quote.getQuoteNumber(),
                "Quote " + quote.getQuoteNumber() + " was sent to the client.",
                frontendUrl + "/quotes/" + quoteId, quoteId.toString());

        return toResponse(quote);
    }

    @Transactional
    public QuoteResponse acceptQuote(TenantId tenantId, UUID quoteId) {
        Quote quote = findActiveQuote(tenantId, quoteId);
        quote.accept();
        quoteRepository.save(quote);

        staffNotifier.notify(tenantId, NotificationType.QUOTE_ACCEPTED,
                "Quote accepted: " + quote.getQuoteNumber(),
                "The client accepted quote " + quote.getQuoteNumber() + ". Ready to convert to an invoice.",
                frontendUrl + "/quotes/" + quoteId, quoteId.toString());

        return toResponse(quote);
    }

    @Transactional
    public QuoteResponse rejectQuote(TenantId tenantId, UUID quoteId) {
        Quote quote = findActiveQuote(tenantId, quoteId);
        quote.reject();
        quoteRepository.save(quote);
        log.info("Rejected quote={} tenant={}", quoteId, tenantId);

        staffNotifier.notify(tenantId, NotificationType.QUOTE_REJECTED,
                "Quote rejected: " + quote.getQuoteNumber(),
                "Quote " + quote.getQuoteNumber() + " was rejected.",
                frontendUrl + "/quotes/" + quoteId, quoteId.toString());

        return toResponse(quote);
    }

    @Transactional
    public UUID convertToInvoice(TenantId tenantId, UUID quoteId) { return convertToInvoice(tenantId, quoteId, null); }

    /** Optional so existing constructors and tests are unaffected; without it a quote can only be invoiced whole. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BranchService branchService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrencyService currencyService;

    /** Percent of the quote invoiced so far by invoices that have not been voided. */
    BigDecimal billedPercent(TenantId tenantId, UUID quoteId) {
        if (jdbc == null) return BigDecimal.ZERO;
        BigDecimal v = jdbc.queryForObject("SELECT COALESCE(SUM(b.percent), 0) FROM inv_quote_billing b JOIN invoices i ON i.id = b.invoice_id "
                + "WHERE b.tenant_id = ? AND b.quote_id = ? AND i.status <> 'CANCELLED'", BigDecimal.class, tenantId.getValue(), quoteId);
        return v == null ? BigDecimal.ZERO : v;
    }

    /** What earlier invoices took of each quote line, by sort order. */
    private java.util.Map<Integer, BigDecimal> billedNetBySortOrder(TenantId tenantId, UUID quoteId) {
        java.util.Map<Integer, BigDecimal> m = new java.util.HashMap<>();
        if (jdbc == null) return m;
        jdbc.query("SELECT li.sort_order, SUM(li.line_total) FROM invoice_line_items li JOIN inv_quote_billing b ON b.invoice_id = li.invoice_id "
                + "JOIN invoices i ON i.id = b.invoice_id WHERE b.tenant_id = ? AND b.quote_id = ? AND i.status <> 'CANCELLED' GROUP BY li.sort_order",
                rs -> { m.put(rs.getInt(1), rs.getBigDecimal(2)); }, tenantId.getValue(), quoteId);
        return m;
    }

    /**
     * Invoices the quote whole ({@code percent} null) or a part of it: a deposit, then later parts, the last taking what is
     * left of every line. A quote stays accepted until its last part is invoiced.
     */
    @Transactional
    public UUID convertToInvoice(TenantId tenantId, UUID quoteId, BigDecimal percent) {
        Quote quote = findActiveQuote(tenantId, quoteId);
        if (jdbc != null) jdbc.query("SELECT id FROM quotes WHERE id = ? AND tenant_id = ? FOR UPDATE", rs -> {}, quoteId, tenantId.getValue());
        BigDecimal billed = billedPercent(tenantId, quoteId);
        if (percent == null && billed.signum() > 0)
            throw new IllegalStateException("Part of this quote has already been invoiced. Invoice the balance instead.");
        if (percent != null) {
            if (jdbc == null) throw new IllegalStateException("Invoicing a quote in parts is not available");
            String why = QuoteBillingRules.problem(percent, billed, quote.getStatus().name());
            if (why != null) throw new IllegalStateException(why);
        }
        boolean wholeQuote = percent == null || QuoteBillingRules.isFinal(percent, billed);

        if (quote.getStatus() != QuoteStatus.ACCEPTED) {
            throw new IllegalStateException(
                    "Only ACCEPTED quotes can be converted to invoices"
            );
        }

        usageCap.requireCapacity(tenantId);   // hard invoice cap: the quote stays accepted and can be converted when there is room
        String quoteCurrency = currencyService == null ? null : currencyService.currencyOf("quotes", quoteId, tenantId);
        java.math.BigDecimal quoteRate = quoteCurrency == null ? null : currencyService.rateOf("quotes", quoteId, tenantId);
        if (quoteCurrency != null && percent != null)
            throw new IllegalStateException("A quote in " + quoteCurrency + " is invoiced in full. Invoicing it in parts is not available for foreign currencies.");
        UUID quoteBranch = branchService == null ? null : branchService.branchOf("quotes", quoteId, tenantId);
        String branchCode = branchService == null ? null : branchService.codeOf(tenantId, quoteBranch);
        String invoiceNumber = branchCode == null ? invoiceNumberGenerator.next(tenantId) : invoiceNumberGenerator.next(tenantId, branchCode);

        Invoice invoice = Invoice.createFromQuote(
                tenantId, quote.getCustomerId(),
                quote.getId(), invoiceNumber,
                quote.getSubtotal(), quote.getVatTotal(), quote.getTotal(),
                quote.getWalkinClientName(),
                quote.getWalkinClientEmail(),
                quote.getWalkinClientPhone()
        );
        LocalDate issueDay = today(tenantId);
        java.util.Map<Integer, QuoteBillingRules.Piece> pieces = new java.util.HashMap<>();
        if (percent != null) {
            QuoteBillingRules.pieces(quote.getLineItems().stream()
                            .map(q -> new QuoteBillingRules.QuoteLine(q.getSortOrder(), q.getDescription(), q.getLineTotal())).toList(),
                    percent, billed, billedNetBySortOrder(tenantId, quoteId)).forEach(pc -> pieces.put(pc.sortOrder(), pc));
        }
        quote.getLineItems().forEach(qli -> {
            QuoteBillingRules.Piece pc = pieces.get(qli.getSortOrder());
            if (percent != null && pc == null) return;   // nothing left of this line to invoice
            InvoiceLineItem ili = quoteCurrency != null && qli.getForeignUnitPrice() != null
                    ? InvoiceLineItem.createForeign(invoice, tenantId, qli.getCatalogueItemId(), qli.getDescription(), qli.getUnit(), qli.getQuantity(),
                            qli.getForeignUnitPrice(), vatRerate == null ? qli.getVatRate() : vatRerate.rate(tenantId, qli.getVatRate(), quote.getCreatedAt(), issueDay),
                            qli.getSortOrder(), qli.getDiscountPercent(), quoteRate)
                    : InvoiceLineItem.create(
                    invoice, tenantId,
                    qli.getCatalogueItemId(), percent == null ? qli.getDescription() : pc.description(),
                    percent == null ? qli.getUnit() : "item", percent == null ? qli.getQuantity() : BigDecimal.ONE,
                    percent == null ? qli.getUnitPrice() : pc.net(),
                    vatRerate == null ? qli.getVatRate() : vatRerate.rate(tenantId, qli.getVatRate(), quote.getCreatedAt(), issueDay),
                    qli.getSortOrder(),
                    percent == null ? qli.getDiscountPercent() : java.math.BigDecimal.ZERO
            );
            invoice.addLineItem(ili);
        });
        // The totals follow the lines as issued, not the quote's, because the VAT may have been re-rated.
        invoice.recalculateTotals();

        invoiceRepository.save(invoice);
        if (quoteBranch != null) branchService.stamp("invoices", invoice.getId(), tenantId, quoteBranch);
        if (quoteCurrency != null) currencyService.stamp("invoices", invoice.getId(), tenantId, quoteCurrency, quoteRate);
        if (percent != null)
            jdbc.update("INSERT INTO inv_quote_billing (tenant_id, quote_id, invoice_id, percent, is_final) VALUES (?,?,?,?,?)",
                    tenantId.getValue(), quoteId, invoice.getId(), percent, wholeQuote);
        LocalDate dueDate = paymentTermsResolver.resolveDueDate(tenantId, invoice.getCustomerId(), today(tenantId));
        invoice.markIssued(dueDate);
        // INV-01: this path used to issue the invoice without telling the ledger. The posting is once per invoice, so
        // it is safe if anything else also announces it.
        eventPublisher.publishEvent(za.co.handyflow.platform.invoicing.InvoiceIssuedEvent.of(
                tenantId, invoice.getId(), invoice.getInvoiceNumber(), invoice.getCustomerId(),
                invoice.getSubtotal(), invoice.getVatTotal(), invoice.getTotal()));
        if (wholeQuote) {
            quote.markInvoiced();
            quoteRepository.save(quote);
        }

        if (quote.getCustomerId() != null) {
            try {
                crmFacade.notifyInvoiceLinked(tenantId, quote.getCustomerId(), invoice.getId(), null);
            } catch (RuntimeException e) {
                log.warn("Could not record invoice={} on the customer timeline: {}", invoice.getId(), e.getMessage());
            }
        }

        log.info("Converted quote={} to invoice={}", quoteId, invoice.getId());

        try {
            // FIX: this previously emailed tenant.email() — the business's own
            // company email — instead of the customer's. Every other send in
            // this file (sendQuote, sendExpiryReminder) correctly resolves the
            // client's email first and skips sending (with a log line) if none
            // is on file; this path had drifted from that pattern. Reusing
            // resolveClientEmail/resolveClientName here also removes the
            // duplicate inline customer-name lookup that was sitting right
            // next to the bug.
            String clientEmail = resolveClientEmail(quote, tenantId);
            if (clientEmail != null && !clientEmail.isBlank()) {
                String customerName = resolveClientName(quote, tenantId);
                tenantFacade.findTenantDetails(tenantId).ifPresent(tenant -> {

                    String amount = za.co.handyflow.platform.shared.document.DocumentFormat.money(invoice.getTotal());

                    byte[] pdfBytes = invoicePdfService.generateInvoicePdf(
                            invoice.getId(), tenantId);

                    mailer.send(tenantId, EmailOutboxService.DocRef.invoice(invoice.getId(), "INVOICE"), clientEmail,
                            "Invoice " + invoiceNumber + " from " + tenant.companyName(),
                            InvoiceEmails.invoiceFromQuote(tenant.companyName(), customerName, invoiceNumber, amount),
                            java.util.List.of(new EmailService.Attachment(invoiceNumber + ".pdf", pdfBytes, "application/pdf")));

                    // FIX: backlog 4.6 (Piece A) — was never actually
                    // added here (only a broken copy ended up in
                    // sendQuote() instead, now fixed separately). Logs
                    // this outbound invoice email onto the customer's
                    // communication log automatically, same log
                    // CustomerCommunicationService already backs for
                    // manual entries. Only when quote.getCustomerId() is
                    // real — a walk-in quote's client email has nothing
                    // to log against.
                    if (quote.getCustomerId() != null) {
                        crmFacade.logCommunication(tenantId, quote.getCustomerId(),
                                "EMAIL", "OUTBOUND",
                                "Invoice " + invoiceNumber + " emailed to " + customerName,
                                java.time.Instant.now(), UserContext.getCurrentUserId());
                    }
                });
            } else {
                log.warn("Invoice={} converted from quote={} but no client email on file — PDF not emailed",
                        invoiceNumber, quoteId);
            }
        } catch (Exception e) {
            log.warn("Invoice notification/PDF not sent: {}", e.getMessage());
        }

        return invoice.getId();
    }

    @Transactional
    public void softDeleteQuote(TenantId tenantId, UUID quoteId) {
        Quote quote = findActiveQuote(tenantId, quoteId);
        quote.softDelete(UserContext.getCurrentUserId());
        quoteRepository.save(quote);
    }

    /** How much of a quote has been invoiced and by which invoices. */
    @Transactional(readOnly = true)
    public QuoteBilling billing(TenantId tenantId, UUID quoteId) {
        findActiveQuote(tenantId, quoteId);
        BigDecimal billed = billedPercent(tenantId, quoteId);
        java.util.List<QuoteBilling.Part> parts = new java.util.ArrayList<>();
        if (jdbc != null)
            jdbc.query("SELECT b.invoice_id, i.invoice_number, b.percent, i.total, i.status FROM inv_quote_billing b JOIN invoices i ON i.id = b.invoice_id "
                    + "WHERE b.tenant_id = ? AND b.quote_id = ? ORDER BY b.created_at",
                    rs -> { parts.add(new QuoteBilling.Part(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getString(5))); },
                    tenantId.getValue(), quoteId);
        return new QuoteBilling(billed, BigDecimal.valueOf(100).subtract(billed).max(BigDecimal.ZERO), parts);
    }

    public record QuoteBilling(BigDecimal billedPercent, BigDecimal remainingPercent, java.util.List<Part> invoices) {
        public record Part(UUID invoiceId, String invoiceNumber, BigDecimal percent, BigDecimal total, String status) {}
    }

    /** Called by InvoicingScheduler's expiry-reminder job. */
    @Transactional
    void sendExpiryReminder(Quote quote) {
        try {
            long daysRemaining = java.time.Duration.between(
                    java.time.Instant.now(), quote.getExpiresAt()).toDays() + 1;

            String clientEmail = resolveClientEmail(quote, quote.getTenantId());
            if (clientEmail != null && !clientEmail.isBlank()) {
                tenantFacade.findTenantDetails(quote.getTenantId()).ifPresent(tenant -> {
                    String clientName = resolveClientName(quote, quote.getTenantId());
                    String amount = za.co.handyflow.platform.shared.document.DocumentFormat.money(quote.getTotal());
                    String acceptUrl = frontendUrl + "/q/" + quote.getPublicAccessToken();
                    mailer.send(quote.getTenantId(), EmailOutboxService.DocRef.quote(quote.getId(), "QUOTE_EXPIRING"), clientEmail,
                            "Quote " + quote.getQuoteNumber() + " from " + tenant.companyName() + " is expiring soon",
                            InvoiceEmails.quoteExpiring(tenant.companyName(), clientName, quote.getQuoteNumber(), amount, (int) daysRemaining, acceptUrl),
                            java.util.List.of());
                });
            }

            staffNotifier.notify(quote.getTenantId(), NotificationType.QUOTE_EXPIRING_SOON,
                    "Quote expiring soon: " + quote.getQuoteNumber(),
                    "Quote " + quote.getQuoteNumber() + " expires in " + daysRemaining + " day(s).",
                    frontendUrl + "/quotes/" + quote.getId(), quote.getId().toString());

            quote.markExpiryReminderSent();
            quoteRepository.save(quote);
        } catch (Exception e) {
            log.warn("Failed to send expiry reminder for quote={}: {}", quote.getId(), e.getMessage());
        }
    }

    private Quote findActiveQuote(TenantId tenantId, UUID quoteId) {
        return quoteRepository.findActiveById(tenantId, quoteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Quote", quoteId.toString()
                ));
    }

    private String resolveClientEmail(Quote quote, TenantId tenantId) {
        if (quote.getCustomerId() != null) {
            return crmFacade.findCustomerById(tenantId, quote.getCustomerId())
                    .map(c -> c.email())
                    .orElse(null);
        }
        return quote.getWalkinClientEmail();
    }

    private String resolveClientName(Quote quote, TenantId tenantId) {
        if (quote.getCustomerId() != null) {
            return crmFacade.findCustomerById(tenantId, quote.getCustomerId())
                    .map(c -> c.name()).orElse("Customer");
        }
        return quote.getWalkinClientName() != null ? quote.getWalkinClientName() : "Client";
    }

    private QuoteResponse toResponse(Quote q) {
        var lineItems = q.getLineItems().stream()
                .map(li -> new LineItemResponse(
                        li.getId(), li.getCatalogueItemId(),
                        li.getDescription(), li.getUnit(),
                        li.getQuantity(), li.getUnitPrice(),
                        li.getVatRate(), li.getLineTotal(), li.getVatAmount(), li.getDiscountPercent()
                )).toList();

        return new QuoteResponse(
                q.getId(), q.getQuoteNumber(), q.getStatus().name(),
                q.getCustomerId(), q.getTitle(), q.getNotes(),
                q.getSubtotal(), q.getVatTotal(), q.getTotal(),
                q.getCurrency(), q.getSentAt(), q.getExpiresAt(),
                q.getAcceptedAt(), lineItems, q.getCreatedAt(),
                q.getWalkinClientName(),
                q.getWalkinClientEmail(),
                q.getWalkinClientPhone(),
                q.getFirstViewedAt(),
                q.getLastViewedAt(),
                q.getViewCount(),
                q.getAcceptedByName(),
                q.getRejectedAt(),
                q.getRejectionReason()
        );
    }
}