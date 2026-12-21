package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ClientComplianceDeadline;
import za.co.handyflow.platform.complianceservices.domain.model.ClientComplianceRegistration;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceClient;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceDocumentRequest;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientComplianceDeadlineRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientComplianceRegistrationRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceClientRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceDocumentRequestRepository;
import za.co.handyflow.platform.complianceservices.dto.QuoteDtos.QuoteView;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** The client-facing PDFs: a quote, and a one-page compliance status report. Both are branded as the practice. */
@Service
@RequiredArgsConstructor
public class CsClientDocumentService {

    private final ComplianceQuoteService quotes;
    private final ComplianceClientRepository clients;
    private final ClientComplianceRegistrationRepository registrations;
    private final ClientComplianceDeadlineRepository deadlines;
    private final ComplianceDocumentRequestRepository requests;
    private final TenantFacade tenants;
    private final HtmlPdfDocumentRenderer renderer;

    public record Pdf(byte[] bytes, String fileName) {}

    @Transactional(readOnly = true)
    public Pdf quote(TenantId tenantId, UUID clientId, UUID quoteId, LocalDate today) {
        ComplianceClient c = client(tenantId, clientId);
        QuoteView q = quotes.get(tenantId, clientId, quoteId, today);
        String html = CsDocumentHtml.page(letterhead(tenantId), "Quote", q.quoteNumber(), "Prepared for " + c.getName(), CsQuoteHtml.watermark(q.status()),
                CsQuoteHtml.html(q, c.getName(), c.getRegistrationNumber()));
        return new Pdf(renderer.print(html), safe("Quote " + q.quoteNumber() + " " + c.getName()) + ".pdf");
    }

    @Transactional(readOnly = true)
    public Pdf statusReport(TenantId tenantId, UUID clientId, LocalDate today) {
        ComplianceClient c = client(tenantId, clientId);
        List<CsStatusReportHtml.Registration> regs = registrations.findByClient(tenantId, clientId).stream()
                .filter(r -> "ACTIVE".equals(r.getStatus()))
                .sorted(Comparator.comparing((ClientComplianceRegistration r) -> r.getExpiryDate() == null ? LocalDate.MAX : r.getExpiryDate()))
                .map(r -> new CsStatusReportHtml.Registration(r.getAuthority(), r.getRegistrationType(), r.getRegistrationNumber(), r.getStatus(), r.getExpiryDate())).toList();
        LocalDate horizon = today.plusDays(CsStatusReportHtml.LOOKAHEAD_DAYS);
        List<CsStatusReportHtml.Deadline> dl = deadlines.findPendingByClient(tenantId, clientId).stream()
                .filter(d -> !d.getDueDate().isAfter(horizon))
                .sorted(Comparator.comparing(ClientComplianceDeadline::getDueDate))
                .map(d -> new CsStatusReportHtml.Deadline(d.getDescription(), d.getDueDate())).toList();
        List<CsStatusReportHtml.Request> rq = requests.findForClient(tenantId, clientId).stream()
                .filter(r -> "OPEN".equals(r.getStatus()))
                .sorted(Comparator.comparing((ComplianceDocumentRequest r) -> r.getDueDate() == null ? LocalDate.MAX : r.getDueDate()))
                .map(r -> new CsStatusReportHtml.Request(r.getTitle(), r.getDueDate())).toList();
        String number = "As at " + CsDocumentHtml.dateShort(today);
        String html = CsDocumentHtml.page(letterhead(tenantId), "Compliance status", number, c.getName(), null,
                CsStatusReportHtml.html(c.getName(), c.getRegistrationNumber(), today, regs, dl, rq));
        return new Pdf(renderer.print(html), safe("Compliance status " + c.getName() + " " + today) + ".pdf");
    }

    private ComplianceClient client(TenantId tenantId, UUID clientId) {
        return clients.findByIdForTenant(tenantId, clientId).orElseThrow(() -> new ResourceNotFoundException("ComplianceClient", clientId.toString()));
    }

    private CsDocumentHtml.Letterhead letterhead(TenantId tenantId) {
        return CsPdfBranding.letterhead(tenants.findTenantDetails(tenantId).orElse(null), tenants.findBrandColor(tenantId).orElse(null));
    }

    /** A download name with only letters, digits, spaces and . _ - */
    static String safe(String s) {
        String t = s == null ? "" : s.replaceAll("[^A-Za-z0-9 ._-]", "").replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) t = "Document";
        return t.length() > 90 ? t.substring(0, 90).trim() : t;
    }
}
