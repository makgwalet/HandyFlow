package za.co.handyflow.platform.supplychain.application.internal.documents;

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
 * The tenant's name, logo, colour, address and contact lines for the head and foot of every Supply Chain document,
 * read from the company profile in Settings (replaces the raw {@code SELECT name, vat_number FROM tenants} the old
 * OpenPDF generators used, which printed "HandyFlow" and no address). Missing parts are simply left out.
 */
@Component
@RequiredArgsConstructor
public class ScmLetterhead {

    private final TenantFacade tenantFacade;

    public record Letterhead(DocumentBranding brand, ScmDocModels.Company company) {}

    public Letterhead forTenant(TenantId tenantId) {
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(t == null ? null : t.companyName(),
                tenantFacade.findBrandColor(tenantId).orElse(null), t == null ? null : t.logoUrl(), null, true);
        return new Letterhead(brand, company(brand.companyName(), t));
    }

    static ScmDocModels.Company company(String name, TenantDetails t) {
        if (t == null) return company(name, null, null, null, null);
        return company(name, t.address(), t.phone(), t.email(), t.vatNumber());
    }

    /** Pure form, for tests: address map keys street, suburb, city, postalCode. */
    static ScmDocModels.Company company(String name, Map<String, String> address, String phone, String email, String vat) {
        List<String> lines = new ArrayList<>();
        if (address != null) {
            String street = address.get("street");
            String rest = join(", ", address.get("suburb"), address.get("city"), address.get("postalCode"));
            if (!ScmDocKit.blank(street)) lines.add(street.trim());
            if (!ScmDocKit.blank(rest)) lines.add(rest);
        }
        String contact = join(" · ", phone, email);
        if (!ScmDocKit.blank(contact)) lines.add(contact);
        String taxLine = ScmDocKit.blank(vat) ? null : "VAT " + vat.trim();
        String footer = join(" · ", name, taxLine, phone, email);
        return new ScmDocModels.Company(name, lines, taxLine, footer, ScmDocKit.blank(email) ? null : email.trim());
    }

    static String join(String sep, String... parts) {
        List<String> keep = new ArrayList<>();
        for (String p : parts) if (!ScmDocKit.blank(p)) keep.add(p.trim());
        return String.join(sep, keep);
    }
}
