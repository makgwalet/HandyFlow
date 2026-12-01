package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.invoicing.domain.model.Quote;
import za.co.handyflow.platform.invoicing.domain.model.QuoteLineItem;
import za.co.handyflow.platform.invoicing.domain.repository.QuoteRepository;
import za.co.handyflow.platform.invoicing.dto.AddLineItemRequest;
import za.co.handyflow.platform.invoicing.dto.CreateQuoteRequest;
import za.co.handyflow.platform.invoicing.dto.QuoteResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Saves a quote as one unit (header, notes and every line, or nothing) and rewrites a draft the same way. The step-by-step
 * path in {@link QuoteService} stays for callers that add lines one at a time.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuoteComposeService {

    private final QuoteRepository quoteRepository;
    private final CrmFacade crmFacade;
    private final QuoteNumberGenerator quoteNumberGenerator;
    private final DocumentVatPolicy vatPolicy;
    private final QuoteService quoteService;

    /** Optional so the constructor other code and tests use is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CatalogueSaleCheck saleCheck;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BranchService branchService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrencyService currencyService;

    @Transactional
    public QuoteResponse create(TenantId tenantId, CreateQuoteRequest req) {
        check(tenantId, req);
        BranchService.Picked branch = branchService == null ? null
                : branchService.resolveForCreate(tenantId, za.co.handyflow.platform.shared.TenantContext.getCurrentUserId(), req.branchId());
        Quote quote = Quote.create(tenantId, req.customerId(),
                branch == null ? quoteNumberGenerator.next(tenantId) : quoteNumberGenerator.next(tenantId, branch.code()), req.title().trim(),
                null, null, null);
        fill(quote, tenantId, req);
        quoteRepository.save(quote);
        if (branch != null) branchService.stamp("quotes", quote.getId(), tenantId, branch.id());
        if (currencyService != null) currencyService.stamp("quotes", quote.getId(), tenantId, req.currency(), req.exchangeRate());
        if (req.customerId() != null) {
            try {
                crmFacade.notifyQuoteLinked(tenantId, req.customerId(), quote.getId(), null);
            } catch (RuntimeException e) {
                log.warn("Could not record quote={} on the customer timeline: {}", quote.getQuoteNumber(), e.getMessage());
            }
        }
        log.info("Created quote={} tenant={} lines={}", quote.getQuoteNumber(), tenantId, quote.getLineItems().size());
        return quoteService.getQuote(tenantId, quote.getId());
    }

    /** Replaces a draft's header and lines. Anything but a draft is refused (409). */
    @Transactional
    public QuoteResponse update(TenantId tenantId, UUID id, CreateQuoteRequest req) {
        Quote quote = quoteRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Quote", id.toString()));
        String notDraft = DocumentRules.editProblem(quote.getStatus().name(), "quote");
        if (notDraft != null) throw new IllegalStateException(notDraft);
        check(tenantId, req);
        fill(quote, tenantId, req);
        quoteRepository.save(quote);
        if (currencyService != null) currencyService.stamp("quotes", quote.getId(), tenantId, req.currency(), req.exchangeRate());
        log.info("Edited draft quote={} lines={}", quote.getQuoteNumber(), quote.getLineItems().size());
        return quoteService.getQuote(tenantId, id);
    }

    private void check(TenantId tenantId, CreateQuoteRequest req) {
        String problem = DocumentRules.titleProblem(req.title());
        if (problem == null) problem = DocumentRules.clientProblem(req.customerId(), req.walkinClientName());
        if (problem == null) problem = DocumentRules.linesProblem(DocumentVatPolicy.asLines(req.lines()), false);
        if (problem == null) problem = CurrencyRules.problem(req.currency(), req.exchangeRate());
        if (problem == null && saleCheck != null) problem = saleCheck.problem(tenantId, req.lines(), !CurrencyRules.isBase(req.currency()));
        if (problem != null) throw new IllegalArgumentException(problem);
        if (req.customerId() != null && !crmFacade.customerExists(tenantId, req.customerId())) {
            throw new ResourceNotFoundException("Customer", req.customerId().toString());
        }
        za.co.handyflow.platform.crm.CustomerGate.requireNotBlocked(crmFacade, tenantId, req.customerId());
    }

    private void fill(Quote quote, TenantId tenantId, CreateQuoteRequest req) {
        quote.editDraft(req.customerId(), req.title().trim(), blankToNull(req.notes()),
                blankToNull(req.walkinClientName()), blankToNull(req.walkinClientEmail()), blankToNull(req.walkinClientPhone()));
        List<AddLineItemRequest> lines = req.lines() == null ? List.of() : req.lines();
        for (int i = 0; i < lines.size(); i++) {
            AddLineItemRequest l = lines.get(i);
            quote.addLineItem(CurrencyRules.isBase(req.currency())
                    ? QuoteLineItem.create(quote, tenantId, l.catalogueItemId(), l.description().trim(), l.unit().trim(),
                            l.quantity(), l.unitPrice(), vatPolicy.rateFor(tenantId, l), i, l.discountPercent())
                    : QuoteLineItem.createForeign(quote, tenantId, l.catalogueItemId(), l.description().trim(), l.unit().trim(),
                            l.quantity(), l.unitPrice(), vatPolicy.rateFor(tenantId, l), i, l.discountPercent(), req.exchangeRate()));
        }
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
