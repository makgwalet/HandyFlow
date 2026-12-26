package za.co.handyflow.platform.warehousing.application.internal.documents;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.warehousing.application.internal.WhseProfileService;
import za.co.handyflow.platform.warehousing.domain.model.WhseProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The operator's name, logo, colour, address, VAT number and bank details for the Warehousing documents, read from the
 * company profile in Settings. Contact details missing there are filled from the warehouse profile, which also gives the
 * registration number and the trading name of the warehouse. Whatever is still missing is left out.
 */
@Component
@RequiredArgsConstructor
public class WhseLetterhead {

    private final TenantFacade tenantFacade;
    private final WhseProfileService profileService;

    /** {@code site}: the warehouse's own name when it differs from the company name, otherwise null. */
    public record Letterhead(DocumentBranding brand, WhseDocModels.Company company, String site) {}

    public Letterhead forTenant(TenantId tenantId) {
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        WhseProfile p = profileService.get(tenantId);
        String site = p == null ? null : p.getWarehouseName();
        String name = t != null && !WhseDocKit.blank(t.companyName()) ? t.companyName() : site;
        DocumentBranding brand = DocumentBranding.of(name, tenantFacade.findBrandColor(tenantId).orElse(null),
                t == null ? null : t.logoUrl(), null, true);
        WhseDocModels.Company co = company(brand.companyName(),
                t == null ? null : t.address(), p == null ? null : p.getPhysicalAddress(),
                first(t == null ? null : t.phone(), p == null ? null : p.getContactPhone()),
                first(t == null ? null : t.email(), p == null ? null : p.getContactEmail()),
                t == null ? null : t.vatNumber(), p == null ? null : p.getRegistrationNumber(),
                t == null ? null : new WhseDocModels.Bank(t.bankName(), t.bankAccount(), t.bankBranch()));
        return new Letterhead(brand, co, WhseDocKit.blank(site) || site.trim().equalsIgnoreCase(brand.companyName()) ? null : site.trim());
    }

    /** Pure form, for tests. Address map keys: street, suburb, city, postalCode. */
    static WhseDocModels.Company company(String name, Map<String, String> address, String otherAddress, String phone, String email,
                                         String vat, String registration, WhseDocModels.Bank bank) {
        List<String> lines = new ArrayList<>();
        if (address != null) {
            String street = address.get("street");
            String rest = join(", ", address.get("suburb"), address.get("city"), address.get("postalCode"));
            if (!WhseDocKit.blank(street)) lines.add(street.trim());
            if (!WhseDocKit.blank(rest)) lines.add(rest);
        }
        if (lines.isEmpty() && otherAddress != null) for (String l : otherAddress.split("\\R")) if (!l.isBlank()) lines.add(l.trim());
        String contact = join(" · ", phone, email);
        if (!contact.isEmpty()) lines.add(contact);
        String vatNo = WhseDocKit.blank(vat) ? null : vat.trim();
        String taxLine = join(" · ", vatNo == null ? null : "VAT " + vatNo, WhseDocKit.blank(registration) ? null : "Reg " + registration.trim());
        return new WhseDocModels.Company(name, lines, vatNo, taxLine.isEmpty() ? null : taxLine, join(" · ", name, taxLine, contact), blankToNull(phone),
                blankToNull(email), bank);
    }

    private static String first(String a, String b) { return WhseDocKit.blank(a) ? b : a; }

    private static String blankToNull(String s) { return WhseDocKit.blank(s) ? null : s.trim(); }

    static String join(String sep, String... parts) {
        List<String> keep = new ArrayList<>();
        for (String p : parts) if (!WhseDocKit.blank(p)) keep.add(p.trim());
        return String.join(sep, keep);
    }
}
