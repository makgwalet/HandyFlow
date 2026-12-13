package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Company;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Ctx;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Prints every Security document through the shared OpenHTMLtoPDF renderer (no iText).
 *
 * <p>{@link #context} gathers what each page needs about the company: name, curated brand colour, logo (accepted only as
 * an inline PNG, JPEG or GIF data URI, never fetched from a URL), address, contact and VAT lines, the company's time zone,
 * the issue moment and today's business date. {@link #print} hands the finished HTML to the pass-through template
 * {@code documents/security-document.html}.
 */
@Component
@RequiredArgsConstructor
public class SecurityDocumentPrinter {

    static final String TEMPLATE = "security-document";

    private final TenantFacade tenantFacade;
    private final DocumentRenderer renderer;
    private final BusinessCalendar calendar;

    public Ctx context(TenantId tenantId) {
        TenantDetails td = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.getValue().toString()));
        String name = td.companyName() == null || td.companyName().isBlank() ? "Company" : td.companyName().trim();
        DocumentBranding brand = DocumentBranding.of(name, tenantFacade.findBrandColor(tenantId).orElse(null), td.logoUrl(), null, false);
        return new Ctx(brand, company(name, td), calendar.zone(tenantId), Instant.now(), calendar.today(tenantId));
    }

    public byte[] print(String html) {
        return renderer.pdf(TEMPLATE, Map.of("html", html));
    }

    static Company company(String name, TenantDetails td) {
        List<String> address = new ArrayList<>();
        Map<String, String> a = td.address();
        if (a != null) {
            String street = a.get("street");
            if (street != null) street.lines().map(String::trim).filter(s -> !s.isEmpty()).forEach(address::add);
            if (notBlank(a.get("suburb"))) address.add(a.get("suburb").trim());
            String city = notBlank(a.get("city")) ? a.get("city").trim() : "";
            String postal = notBlank(a.get("postalCode")) ? a.get("postalCode").trim() : "";
            String last = city + (!city.isEmpty() && !postal.isEmpty() ? " " : "") + postal;
            if (!last.isEmpty()) address.add(last);
        }
        List<String> contact = new ArrayList<>();
        if (notBlank(td.phone())) contact.add("Tel " + td.phone().trim());
        if (notBlank(td.email())) contact.add(td.email().trim());
        List<String> reg = new ArrayList<>();
        if (notBlank(td.vatNumber())) reg.add("VAT " + td.vatNumber().trim());
        return new Company(name, address, contact, reg);
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
