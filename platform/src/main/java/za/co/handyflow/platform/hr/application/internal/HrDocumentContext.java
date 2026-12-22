package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.model.HrTaxSettings;
import za.co.handyflow.platform.hr.domain.model.LetterheadRules;
import za.co.handyflow.platform.hr.domain.repository.HrTaxSettingsRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.util.ArrayList;
import java.util.List;

/**
 * What every HR document needs about the employer: the brand (name, colour, logo, as in the company settings) and the employer
 * block (address, contact, PAYE, SDL and UIF references from the payroll tax settings). Missing values are left out, never guessed.
 */
@Component
@RequiredArgsConstructor
public class HrDocumentContext {

    private final TenantFacade tenantFacade;
    private final HrTaxSettingsRepository taxSettingsRepo;

    public record Context(DocumentBranding brand, HrDocumentKit.Employer employer) {}

    public Context of(TenantId tenantId) {
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        String name = t == null || t.companyName() == null || t.companyName().isBlank() ? "The Company" : t.companyName().trim();
        String color = tenantFacade.findBrandColor(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(name, color, t == null ? null : t.logoUrl(), null, true);

        List<String> address = new ArrayList<>();
        String addr = t == null ? null : LetterheadRules.addressLine(t.address());
        if (addr != null) address.add(addr);
        String contact = t == null ? null : LetterheadRules.contactLine(t.phone(), t.email());
        HrTaxSettings s = taxSettingsRepo.findById(tenantId.getValue()).orElse(null);
        return new Context(brand, new HrDocumentKit.Employer(name, address, contact,
                s == null ? null : s.getPayeReference(), s == null ? null : s.getSdlReference(), s == null ? null : s.getUifReference()));
    }
}
