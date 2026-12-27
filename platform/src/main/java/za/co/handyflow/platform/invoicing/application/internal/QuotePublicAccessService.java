package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.invoicing.domain.model.Quote;
import za.co.handyflow.platform.invoicing.domain.repository.QuoteRepository;
import za.co.handyflow.platform.invoicing.dto.LineItemResponse;
import za.co.handyflow.platform.invoicing.dto.PublicQuoteView;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantSession;

import java.util.UUID;

/**
 * Backs the PUBLIC, unauthenticated accept/reject link sent in quote
 * emails. Every method here is reachable by anyone holding a valid token —
 * NOT gated by @PreAuthorize, NOT tenant-scoped by an authenticated
 * principal. The token itself is the credential.
 *
 * Deliberately kept separate from QuoteService (the authenticated,
 * staff-facing service) rather than adding public methods there — makes it
 * obvious at a glance which methods are safe to expose without
 * authentication, and prevents an accidental future addition to
 * QuoteService from being reachable by an unauthenticated caller by
 * mistake.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QuotePublicAccessService {

    private final QuoteRepository quoteRepository;
    private final TenantFacade tenantFacade;
    private final StaffNotifier staffNotifier;
    private final za.co.handyflow.platform.crm.CrmFacade crmFacade;
    private final QuotePdfService quotePdfService;

    /**
     * FIX: "no quote view-tracking" gap — this was the read-only entry
     * point for the public link and the exact place a "viewed" event
     * belongs (it's the only method that runs every time a client actually
     * opens the quote, as opposed to accept/reject which only run when
     * they act on it). No longer readOnly, since recording a view is now a
     * real write.
     */
    @Transactional
    public PublicQuoteView getByToken(UUID token) {
        Quote quote = findByToken(token);
        quote.recordView();
        quoteRepository.save(quote);
        log.info("Quote={} viewed via public link (viewCount={})", quote.getId(), quote.getViewCount());
        // NOTE: deliberately no staff notification on first view — this
        // session doesn't have NotificationType.java in context, and a
        // wrong guess at a new enum constant there breaks compilation
        // (same reasoning behind every other place this session skipped
        // adding a new notification type). The audit's actual ask —
        // "know a quote was opened" — is satisfied by exposing
        // firstViewedAt/viewCount on QuoteResponse for the UI to surface.
        // A "quote viewed" push notification, edge-triggered on first view
        // only, would be a one-line addition here once that file's
        // available.
        return toView(quote);
    }

    @Transactional
    public PublicQuoteView acceptByToken(UUID token, String name) {
        String signedBy = PublicQuoteRules.cleanName(name);
        Quote quote = findByToken(token);
        if (!quote.isPubliclyActionable()) {
            throw new IllegalStateException("This quote can no longer be actioned online.");
        }
        quote.acceptAs(signedBy);
        quoteRepository.save(quote);
        log.info("Quote={} accepted via public link", quote.getId());

        staffNotifier.notify(quote.getTenantId(),
                NotificationType.QUOTE_ACCEPTED,
                "Quote accepted online: " + quote.getQuoteNumber(),
                signedBy + " accepted quote " + quote.getQuoteNumber() + " via the emailed link.",
                "/quotes/" + quote.getId(), quote.getId().toString());

        return toView(quote);
    }

    @Transactional
    public PublicQuoteView rejectByToken(UUID token, String reason) {
        String why = PublicQuoteRules.cleanReason(reason);
        Quote quote = findByToken(token);
        if (!quote.isPubliclyActionable()) {
            throw new IllegalStateException("This quote can no longer be actioned online.");
        }
        quote.rejectWithReason(why);
        quoteRepository.save(quote);
        log.info("Quote={} rejected via public link", quote.getId());

        staffNotifier.notify(quote.getTenantId(),
                NotificationType.QUOTE_REJECTED,
                "Quote rejected online: " + quote.getQuoteNumber(),
                "The client declined quote " + quote.getQuoteNumber() + " via the emailed link."
                        + (why == null ? "" : " Reason: " + why),
                "/quotes/" + quote.getId(), quote.getId().toString());

        return toView(quote);
    }

    /** The quote's PDF for the person holding the link. Viewing it does not count as opening the quote page. */
    @Transactional(readOnly = true)
    public PdfFile pdfByToken(UUID token) {
        Quote quote = findByToken(token);
        return new PdfFile(quote.getQuoteNumber() + ".pdf",
                quotePdfService.generateQuotePdf(quote.getId(), quote.getTenantId()));
    }

    public record PdfFile(String filename, byte[] bytes) {}

    private Quote findByToken(UUID token) {
        return TenantSession.enter(quoteRepository.findByPublicAccessToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("Quote", "link")), Quote::getTenantId);
    }

    private PublicQuoteView toView(Quote q) {
        var lineItems = q.getLineItems().stream()
                .map(li -> new LineItemResponse(
                        li.getId(), li.getCatalogueItemId(),
                        li.getDescription(), li.getUnit(),
                        li.getQuantity(), li.getUnitPrice(),
                        li.getVatRate(), li.getLineTotal(), li.getVatAmount(), li.getDiscountPercent()
                )).toList();

        var tenant = tenantFacade.findTenantDetails(q.getTenantId());
        String companyName = tenant.map(t -> t.companyName()).orElse("");

        String clientName = q.getWalkinClientName();
        if (q.getCustomerId() != null) {
            try {
                clientName = crmFacade.findCustomerById(q.getTenantId(), q.getCustomerId())
                        .map(c -> c.name()).orElse(clientName);
            } catch (Exception e) {
                log.warn("Customer lookup failed for public quote {}: {}", q.getId(), e.getMessage());
            }
        }

        return new PublicQuoteView(
                q.getQuoteNumber(), q.getStatus().name(), companyName, q.getTitle(),
                q.getSubtotal(), q.getVatTotal(), q.getTotal(), q.getCurrency(),
                q.getExpiresAt(), lineItems, q.isPubliclyActionable(),
                clientName, q.getNotes(),
                tenant.map(t -> t.email()).orElse(null), tenant.map(t -> t.phone()).orElse(null),
                q.getAcceptedByName(), q.getAcceptedAt(), q.getRejectedAt(), q.getRejectionReason()
        );
    }
}