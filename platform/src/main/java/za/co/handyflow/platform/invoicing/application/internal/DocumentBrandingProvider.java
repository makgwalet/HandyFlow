package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;

/** The tenant's name, curated brand colour and logo as they appear on a customer document. */
@Component
@RequiredArgsConstructor
public class DocumentBrandingProvider {

    private final TenantFacade tenantFacade;

    public DocumentBranding forTenant(TenantDetails tenant, TenantId tenantId) {
        String color = tenantFacade.findBrandColor(tenantId).orElse(null);
        return DocumentBranding.of(tenant.companyName(), color, tenant.logoUrl(), null, true);
    }
}
