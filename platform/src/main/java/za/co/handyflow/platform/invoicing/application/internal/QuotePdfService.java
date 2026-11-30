package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.invoicing.domain.model.Quote;
import za.co.handyflow.platform.invoicing.domain.model.QuoteStatus;
import za.co.handyflow.platform.invoicing.domain.repository.QuoteRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * A quotation as a PDF (or the same page as HTML). Layout is {@code resources/documents/quote.html};
 * wording and sums are in {@link QuoteDocumentModel}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuotePdfService {

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    private java.time.ZoneId zone(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId); }

    private LocalDate today(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId); }

    private final QuoteRepository          quoteRepository;
    private final TenantFacade             tenantFacade;
    private final CrmFacade                crmFacade;
    private final DocumentRenderer         renderer;
    private final DocumentBrandingProvider brandingProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CustomFieldService customFieldService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrencyService currencyService;

    @Transactional(readOnly = true)
    public byte[] generateQuotePdf(UUID quoteId, TenantId tenantId) {
        byte[] pdf = renderer.pdf("quote", model(quoteId, tenantId));
        log.info("Generated PDF quote={} tenant={} bytes={}", quoteId, tenantId, pdf.length);
        return pdf;
    }

    @Transactional(readOnly = true)
    public String generateQuoteHtml(UUID quoteId, TenantId tenantId) {
        return renderer.html("quote", model(quoteId, tenantId));
    }

    private Map<String, Object> model(UUID quoteId, TenantId tenantId) {
        Quote quote = quoteRepository.findActiveByIdWithLineItems(tenantId, quoteId)
                .orElseThrow(() -> new ResourceNotFoundException("Quote", quoteId.toString()));
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));

        CustomerSummary customer = null;
        if (quote.getCustomerId() != null) {
            try {
                customer = crmFacade.findCustomerById(tenantId, quote.getCustomerId()).orElse(null);
            } catch (Exception e) {
                log.warn("Customer lookup failed for quote {}: {}", quoteId, e.getMessage());
            }
        }

        // The quote's date is when it was sent (or created, while still a draft); validity is its real expiry.
        var dateSource = quote.getSentAt() != null ? quote.getSentAt() : quote.getCreatedAt();
        LocalDate quoteDate = dateSource != null ? dateSource.atZone(zone(tenantId)).toLocalDate() : today(tenantId);
        LocalDate validUntil = quote.getExpiresAt() != null ? quote.getExpiresAt().atZone(zone(tenantId)).toLocalDate() : null;

        var facts = new QuoteDocumentModel.Facts(quote.getCustomerId(), quote.getQuoteNumber(),
                quote.getStatus() == QuoteStatus.DRAFT, quote.getTitle(),
                CustomFieldRules.withPrinted(quote.getNotes(), customFieldService == null ? null : customFieldService.printLines(tenantId, "QUOTE", quoteId)),
                quote.getSubtotal(), quote.getVatTotal(), quote.getTotal(),
                quote.getWalkinClientName(), quote.getWalkinClientEmail(), quote.getWalkinClientPhone(),
                quote.getLineItems().stream()
                        .map(l -> new InvoiceFacts.Item(l.getDescription(), l.getUnit(), l.getQuantity(), l.getUnitPrice(),
                                l.getVatRate(), l.getLineTotal(), l.getVatAmount(), l.getDiscountPercent()))
                        .toList());
        String foreign = currencyService == null ? null : currencyService.currencyOf("quotes", quoteId, tenantId);
        java.math.BigDecimal rate = foreign == null ? null : currencyService.rateOf("quotes", quoteId, tenantId);
        QuoteDocumentModel doc;
        if (foreign != null && rate != null) {
            var shape = new InvoiceFacts(facts.customerId(), facts.number(), null, facts.title(), facts.notes(), facts.subtotal(), facts.vatTotal(), facts.total(),
                    null, null, null, null, facts.walkinName(), facts.walkinEmail(), facts.walkinPhone(), facts.items(), null, null, null);
            var conv = CurrencyRules.toForeign(shape, quote.getLineItems().stream().map(l -> l.getForeignUnitPrice()).toList(), rate);
            var foreignFacts = new QuoteDocumentModel.Facts(facts.customerId(), facts.number(), facts.draft(), facts.title(),
                    CustomFieldRules.withPrinted(facts.notes(), java.util.List.of(CurrencyRules.note(foreign, rate, facts.total(), facts.vatTotal()))),
                    conv.subtotal(), conv.vatTotal(), conv.total(), facts.walkinName(), facts.walkinEmail(), facts.walkinPhone(), conv.items());
            final CustomerSummary cust = customer;
            doc = za.co.handyflow.platform.shared.document.DocumentFormat.inCurrency(foreign,
                    () -> QuoteDocumentModel.build(foreignFacts, tenant, cust, quoteDate, validUntil));
        } else {
            doc = QuoteDocumentModel.build(facts, tenant, customer, quoteDate, validUntil);
        }
        return Map.of("doc", doc, "brand", brandingProvider.forTenant(tenant, tenantId));
    }
}
