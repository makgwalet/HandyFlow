package za.co.handyflow.platform.complianceservices.application.internal;

import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.util.ArrayList;
import java.util.List;

/** Builds the practice's letterhead from its company details and chosen brand colour. A missing tenant gives a plain "Company" letterhead rather than failing. */
final class CsPdfBranding {
    private CsPdfBranding() {}

    static CsDocumentHtml.Letterhead letterhead(TenantDetails t, String brandColor) {
        String company = t != null && t.companyName() != null && !t.companyName().isBlank() ? t.companyName() : "Company";
        DocumentBranding brand = DocumentBranding.of(company, brandColor, t == null ? null : t.logoUrl(), null, true);
        List<String> contact = new ArrayList<>();
        if (t != null) {
            if (t.email() != null && !t.email().isBlank()) contact.add(t.email().trim());
            if (t.phone() != null && !t.phone().isBlank()) contact.add(t.phone().trim());
            if (t.vatNumber() != null && !t.vatNumber().isBlank()) contact.add("VAT " + t.vatNumber().trim());
        }
        return CsDocumentHtml.Letterhead.of(brand, String.join("  ·  ", contact));
    }
}
