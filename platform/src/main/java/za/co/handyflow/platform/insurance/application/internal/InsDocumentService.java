package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.insurance.application.internal.InsDocuments.*;
import za.co.handyflow.platform.insurance.domain.model.InsPolicy;
import za.co.handyflow.platform.insurance.domain.model.InsuranceRules;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.insurance.dto.InsClaimDtos.ClaimResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Insurance PDFs. The same checks as the screens: tenant, the person's types of cover, and the module. */
@Service
@RequiredArgsConstructor
public class InsDocumentService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH).withZone(SAST);
    static final String TEMPLATE = "insurance-document";

    private final InsPolicyRepository policies;
    private final InsPolicyDetailService detail;
    private final InsClaimService claims;
    private final InsAccess access;
    private final TenantFacade tenants;
    private final DocumentRenderer renderer;

    private record Letterhead(DocumentBranding brand, Company company) {}

    private Letterhead letterhead(TenantId t) {
        TenantDetails d = tenants.findTenantDetails(t).orElse(null);
        DocumentBranding brand = DocumentBranding.of(d == null ? null : d.companyName(), tenants.findBrandColor(t).orElse(null), d == null ? null : d.logoUrl(), null, true);
        List<String> lines = new ArrayList<>();
        String vat = null;
        if (d != null) {
            Map<String, String> a = d.address();
            if (a != null) {
                if (!InsDocuments.blank(a.get("street"))) lines.add(a.get("street").trim());
                String rest = String.join(", ", Arrays.stream(new String[]{a.get("suburb"), a.get("city"), a.get("postalCode")}).filter(s -> !InsDocuments.blank(s)).map(String::trim).toList());
                if (!rest.isEmpty()) lines.add(rest);
            }
            String contact = String.join(" · ", Arrays.stream(new String[]{d.phone(), d.email()}).filter(s -> !InsDocuments.blank(s)).map(String::trim).toList());
            if (!contact.isEmpty()) lines.add(contact);
            vat = InsDocuments.blank(d.vatNumber()) ? null : "VAT " + d.vatNumber().trim();
        }
        String footer = String.join(" · ", Arrays.stream(new String[]{brand.companyName(), vat}).filter(s -> !InsDocuments.blank(s)).toList());
        return new Letterhead(brand, new Company(brand.companyName(), lines, footer));
    }

    private InsPolicy own(TenantId t, UUID id) {
        InsPolicy p = policies.findActiveById(t, id).orElseThrow(() -> new ResourceNotFoundException("InsPolicy", id.toString()));
        access.requireLine(t, p.getLineOfBusiness());
        access.requirePolicyEntity(t, p.getId());
        return p;
    }

    private static PolicyV view(InsPolicy p) {
        return new PolicyV(p.getPolicyNumber(), p.getInsurerName(), p.getLineOfBusiness(), p.getStatus(), p.getAssetReference(), p.getStartDate(), p.getExpiryDate(),
                p.getSumInsured(), p.getPremiumAmount(), p.getPremiumFrequency(), p.getExcessAmount(), p.getBrokerOrInsurerContact(), p.getNotes());
    }

    private List<ItemV> items(TenantId t, UUID id) {
        return detail.items(t, id).stream().map(i -> new ItemV(i.assetName() != null ? i.assetName() : i.description(), i.assetReference(), i.sumInsured(), i.notes())).toList();
    }

    private byte[] print(String html) { return renderer.pdf(TEMPLATE, Map.of("html", html)); }

    @Transactional(readOnly = true)
    public byte[] schedule(TenantId t, UUID id) {
        InsPolicy p = own(t, id);
        Letterhead lh = letterhead(t);
        List<ContactV> contacts = detail.contacts(t, id).stream().map(c -> new ContactV(c.role(), c.name(), c.phone(), c.email())).toList();
        return print(InsDocuments.schedule(lh.brand(), lh.company(), view(p), items(t, id), contacts, LocalDate.now(SAST)));
    }

    @Transactional(readOnly = true)
    public byte[] proofOfCover(TenantId t, UUID id) {
        InsPolicy p = own(t, id);
        LocalDate today = LocalDate.now(SAST);
        if (!"ACTIVE".equals(p.getStatus()) || p.getStartDate().isAfter(today) || p.getExpiryDate().isBefore(today)) {
            throw new HandyFlowException("Proof of cover can only be issued for cover that is in force today. This policy is " + p.getStatus() + " and runs "
                    + p.getStartDate() + " to " + p.getExpiryDate() + ".", HttpStatus.CONFLICT, "INSURANCE_NOT_IN_FORCE");
        }
        Letterhead lh = letterhead(t);
        return print(InsDocuments.proofOfCover(lh.brand(), lh.company(), view(p), items(t, id), today));
    }

    /** Compares this term with the one it renewed, or, if it has not been renewed yet, with its renewal. */
    @Transactional(readOnly = true)
    public byte[] renewalComparison(TenantId t, UUID id) {
        InsPolicy p = own(t, id);
        InsPolicy older, newer;
        if (p.getRenewalOfPolicyId() != null) {
            older = own(t, p.getRenewalOfPolicyId()); newer = p;
        } else {
            newer = policies.findSuccessors(t, p.getId()).stream().filter(s -> !"CANCELLED".equals(s.getStatus())).findFirst()
                    .orElseThrow(() -> new HandyFlowException("This policy has no renewal to compare with yet.", HttpStatus.CONFLICT, "INSURANCE_NO_RENEWAL"));
            older = p;
        }
        Letterhead lh = letterhead(t);
        return print(InsDocuments.renewalComparison(lh.brand(), lh.company(), view(older), view(newer),
                InsuranceRules.annualPremium(older.getPremiumAmount(), older.getPremiumFrequency()), InsuranceRules.annualPremium(newer.getPremiumAmount(), newer.getPremiumFrequency()), LocalDate.now(SAST)));
    }

    @Transactional(readOnly = true)
    public byte[] claimPack(TenantId t, UUID claimId) {
        ClaimResponse c = claims.get(t, claimId);
        Letterhead lh = letterhead(t);
        ClaimV v = new ClaimV(c.claimNumber(), c.status(), c.incidentType(), c.incidentDate(), c.location(), c.description(), c.reporterName(), c.policyNumber(), c.insurerName(),
                c.insurerReference(), c.estimatedLoss(), c.submittedOn(), c.submittedAmount(), c.approvedAmount(), c.excessAmount(), c.settlementAmount(), c.settledOn(), c.decisionReason(), c.incidentOutsideTerm());
        List<String> assets = c.assets().stream().map(a -> a.assetName() + (InsDocuments.blank(a.description()) ? "" : " — " + a.description())).toList();
        List<DocV> docs = claims.documents(t, claimId).stream().map(d -> new DocV(d.docType(), d.fileName())).toList();
        List<EventV> events = new ArrayList<>(claims.events(t, claimId).stream().map(e -> new EventV(STAMP.format(e.createdAt()), e.actorName(), e.summary() == null ? "" : e.summary())).toList());
        Collections.reverse(events); // oldest first on paper
        return print(InsDocuments.claimPack(lh.brand(), lh.company(), v, assets, docs, events, LocalDate.now(SAST)));
    }
}
