package za.co.handyflow.platform.projects.application.internal.document;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The tenant's name, logo, colour, address and contact lines for the head and foot of every Projects document, read
 * from the company profile in Settings. Missing parts are simply left out; the document still prints.
 */
@Component
@RequiredArgsConstructor
public class PmLetterhead {

    private final TenantFacade tenantFacade;

    public record Letterhead(DocumentBranding brand, PmDocModels.Company company) {}

    public Letterhead forTenant(TenantId tenantId) {
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(t == null ? null : t.companyName(),
                tenantFacade.findBrandColor(tenantId).orElse(null), t == null ? null : t.logoUrl(), null, true);
        return new Letterhead(brand, company(brand.companyName(), t));
    }

    static PmDocModels.Company company(String name, TenantDetails t) {
        List<String> lines = new ArrayList<>();
        String vat = null, phone = null, email = null;
        if (t != null) {
            Map<String, String> a = t.address();
            if (a != null) {
                String street = a.get("street");
                String rest = join(", ", a.get("suburb"), a.get("city"), a.get("postalCode"));
                if (!PmDocKit.blank(street)) lines.add(street.trim());
                if (!PmDocKit.blank(rest)) lines.add(rest);
            }
            phone = t.phone();
            email = t.email();
            vat = t.vatNumber();
            String contact = join(" · ", phone, email);
            if (!PmDocKit.blank(contact)) lines.add(contact);
        }
        String taxLine = PmDocKit.blank(vat) ? null : "VAT " + vat.trim();
        String footer = join(" · ", name, taxLine, phone, email);
        return new PmDocModels.Company(name, lines, taxLine, footer);
    }

    private static String join(String sep, String... parts) {
        List<String> keep = new ArrayList<>();
        for (String p : parts) if (!PmDocKit.blank(p)) keep.add(p.trim());
        return String.join(sep, keep);
    }
}
