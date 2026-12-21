package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTender;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderPersonnel;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderRequirement;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceClient;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderPersonnelRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRequirementRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceClientRepository;
import za.co.handyflow.platform.hr.application.HrFacade;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.util.List;
import java.util.UUID;

import static za.co.handyflow.platform.complianceservices.application.internal.CsDocumentHtml.*;

/**
 * The client tender summary as a PDF, branded as the practice and printed by the platform's HTML engine (OpenHTMLtoPDF, LGPL, embedded Liberation fonts,
 * UTF-8). It replaces the iText 7 (AGPL) version. The header names which client it is for, because a practice manages many. It shows the tender's live state
 * when asked, not a stored copy; the fingerprint in the footer identifies exactly what was printed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientTenderPdfService {

    private final ClientTenderRepository tenderRepository;
    private final ClientTenderRequirementRepository requirementRepository;
    private final ClientTenderPersonnelRepository personnelRepository;
    private final ComplianceClientRepository clientRepository;
    private final TenantFacade tenantFacade;
    private final HrFacade hrFacade;
    private final ClientTenderPricingService pricingService;
    private final HtmlPdfDocumentRenderer renderer;

    /** The summary without pricing: what anyone who can read client tenders may download. */
    public byte[] generateTenderSummaryPdf(TenantId tenantId, UUID clientTenderId) {
        return generateTenderSummaryPdf(tenantId, clientTenderId, false);
    }

    /** With {@code includePricing}, adds the price schedule and how the price is built. The caller decides whether this person may have it (see ClientTenderController). */
    @Transactional(readOnly = true)
    public byte[] generateTenderSummaryPdf(TenantId tenantId, UUID clientTenderId, boolean includePricing) {
        ClientTender tender = tenderRepository.findByIdForTenant(tenantId, clientTenderId)
                .orElseThrow(() -> new ResourceNotFoundException("ClientTender", clientTenderId.toString()));
        ComplianceClient client = clientRepository.findByIdForTenant(tenantId, tender.getClientId())
                .orElseThrow(() -> new ResourceNotFoundException("ComplianceClient", tender.getClientId().toString()));
        List<ClientTenderRequirement> requirements = requirementRepository.findByTender(tenantId, clientTenderId);
        List<ClientTenderPersonnel> personnel = personnelRepository.findByTender(tenantId, clientTenderId);
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));
        String color = tenantFacade.findBrandColor(tenantId).orElse(null);

        List<ClientTenderSummaryHtml.Person> people = personnel.stream().map(p -> {
            var employee = hrFacade.findEmployeeById(tenantId, p.getEmployeeId()).orElse(null);
            return new ClientTenderSummaryHtml.Person(employee != null ? employee.fullName() : "(employee record no longer available)",
                    employee != null ? employee.employeeNumber() : null, p.getRole());
        }).toList();

        ClientTenderSummaryHtml.Print print = new ClientTenderSummaryHtml.Print(
                CsPdfBranding.letterhead(tenant, color), client.getName(), tender.getTenderNumber(), tender.getName(), tender.getStatus(),
                tender.getTenderAuthority(), tender.getAuthorityReferenceNumber(), date(tender.getClosingDate()), date(tender.getBriefingDate()),
                tender.getEstimatedValue() == null ? "—" : money(tender.getEstimatedValue()), tender.getRequiredClassOfWork(),
                requirements.stream().map(r -> new ClientTenderSummaryHtml.Requirement(r.getDescription(), r.getSource(), r.getStatus())).toList(), people,
                includePricing ? pricingService.getPricing(tenantId, clientTenderId) : null);

        String html = CsDocumentHtml.page(print.from(), "Tender summary", print.number(), "Prepared for " + client.getName(), watermark(tender.getStatus()), ClientTenderSummaryHtml.html(print));
        byte[] pdf = renderer.print(html);
        log.info("Client tender summary PDF generated tender={} client={} requirements={} personnel={} tenant={}",
                clientTenderId, tender.getClientId(), requirements.size(), personnel.size(), tenantId);
        return pdf;
    }

    private static String watermark(String status) {
        return "WITHDRAWN".equals(status) ? "WITHDRAWN" : null;
    }
}
